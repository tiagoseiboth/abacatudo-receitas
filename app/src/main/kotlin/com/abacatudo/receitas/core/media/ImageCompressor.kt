package com.abacatudo.receitas.core.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.abacatudo.receitas.data.remote.RemoteErrorKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

sealed interface ImageCompressionResult {
    data class Success(
        val jpegBytes: ByteArray,
        val width: Int,
        val height: Int,
        val exifTakenAtIso: String? = null,
    ) : ImageCompressionResult

    data class Error(
        val kind: RemoteErrorKind,
        val messagePtBr: String,
    ) : ImageCompressionResult
}

/** Redimensiona e comprime imagens para envio eficiente ao Gemini com correção EXIF. */
class ImageCompressor {

    suspend fun compressFromUri(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int = MAX_DIMENSION_PX,
    ): ImageCompressionResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val openedBounds = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
            true
        } ?: false

        if (!openedBounds || bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return@withContext ImageCompressionResult.Error(
                kind = RemoteErrorKind.INVALID_IMAGE,
                messagePtBr = "Não foi possível abrir a imagem selecionada.",
            )
        }

        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val sampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return@withContext ImageCompressionResult.Error(
            kind = RemoteErrorKind.INVALID_IMAGE,
            messagePtBr = "Não foi possível decodificar a imagem selecionada.",
        )

        var rotated: Bitmap = decoded
        var scaled: Bitmap = decoded
        try {
            rotated = applyExifOrientation(decoded, orientation)
            val (targetW, targetH) = computeTargetDimensions(rotated.width, rotated.height, maxDimensionPx)
            scaled = if (targetW != rotated.width || targetH != rotated.height) {
                Bitmap.createScaledBitmap(rotated, targetW, targetH, true)
            } else {
                rotated
            }

            val bytes = compressToTargetSize(scaled)
            if (bytes.size > MAX_OUTPUT_BYTES) {
                return@withContext ImageCompressionResult.Error(
                    kind = RemoteErrorKind.IMAGE_TOO_LARGE,
                    messagePtBr = "A imagem excedeu o limite permitido mesmo após compressão.",
                )
            }
            ImageCompressionResult.Success(
                jpegBytes = bytes,
                width = scaled.width,
                height = scaled.height,
            )
        } finally {
            if (scaled !== rotated) {
                scaled.recycle()
            }
            if (rotated !== decoded) {
                rotated.recycle()
            }
            decoded.recycle()
        }
    }

    /**
     * Comprime foto de check-in de treino para <= 300 KB (`307_200` bytes),
     * lendo apenas `TAG_DATETIME_ORIGINAL` antes de descartar metadados EXIF (inclusive GPS) na recodificação JPEG.
     */
    suspend fun compressCheckinFromUri(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int = CHECKIN_MAX_DIMENSION_PX,
        maxBytes: Int = CHECKIN_MAX_OUTPUT_BYTES,
    ): ImageCompressionResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val openedBounds = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
            true
        } ?: false

        if (!openedBounds || bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return@withContext ImageCompressionResult.Error(
                kind = RemoteErrorKind.INVALID_IMAGE,
                messagePtBr = "Não foi possível abrir a foto selecionada.",
            )
        }

        val (orientation, exifTakenAtIso) = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                val orient = exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
                val rawDate = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                orient to parseExifDateToIso(rawDate)
            } ?: (ExifInterface.ORIENTATION_NORMAL to null)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL to null)

        val sampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return@withContext ImageCompressionResult.Error(
            kind = RemoteErrorKind.INVALID_IMAGE,
            messagePtBr = "Não foi possível decodificar a foto selecionada.",
        )

        var rotated: Bitmap = decoded
        try {
            rotated = applyExifOrientation(decoded, orientation)
            val compressed = selectCompressedBytes(
                initialWidth = rotated.width,
                initialHeight = rotated.height,
                maxDimensionPx = maxDimensionPx,
                maxBytes = maxBytes,
            ) { targetW, targetH, quality ->
                val out = ByteArrayOutputStream()
                val bmp = if (targetW == rotated.width && targetH == rotated.height) {
                    rotated
                } else {
                    Bitmap.createScaledBitmap(rotated, targetW, targetH, true)
                }
                try {
                    // `Bitmap.compress` gera novo JPEG sem metadados EXIF de localização (GPS).
                    bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
                } finally {
                    if (bmp !== rotated) {
                        bmp.recycle()
                    }
                }
                out.toByteArray()
            } ?: return@withContext ImageCompressionResult.Error(
                kind = RemoteErrorKind.IMAGE_TOO_LARGE,
                messagePtBr = "A foto ultrapassou 300 KB mesmo após compressão máxima.",
            )

            ImageCompressionResult.Success(
                jpegBytes = compressed.first,
                width = compressed.second,
                height = compressed.third,
                exifTakenAtIso = exifTakenAtIso,
            )
        } finally {
            if (rotated !== decoded) {
                rotated.recycle()
            }
            decoded.recycle()
        }
    }

    private fun applyExifOrientation(
        bitmap: Bitmap,
        orientation: Int,
    ): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.preScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.preScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun compressToTargetSize(bitmap: Bitmap): ByteArray {
        val qualities = listOf(80, 65, 50)
        var latestBytes = ByteArray(0)
        for (quality in qualities) {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            latestBytes = out.toByteArray()
            if (latestBytes.size <= MAX_OUTPUT_BYTES) {
                return latestBytes
            }
        }
        return latestBytes
    }

    companion object {
        const val MAX_DIMENSION_PX = 1280
        const val MAX_OUTPUT_BYTES = 2_800_000
        const val CHECKIN_MAX_DIMENSION_PX = 1080
        const val CHECKIN_MAX_OUTPUT_BYTES = 307_200

        /**
         * Converte data EXIF padrão `"YYYY:MM:DD HH:MM:SS"` para ISO `"YYYY-MM-DDTHH:MM:SS"`.
         * Retorna `null` para entradas ausentes ou inválidas.
         */
        fun parseExifDateToIso(rawExifDateTime: String?): String? {
            val clean = rawExifDateTime?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val match = Regex("""^(\d{4}):(\d{2}):(\d{2})[ T](\d{2}:\d{2}:\d{2}).*$""").find(clean)
                ?: Regex("""^(\d{4})-(\d{2})-(\d{2})[ T](\d{2}:\d{2}:\d{2}).*$""").find(clean)
                ?: return null
            val (y, m, d, time) = match.destructured
            val year = y.toIntOrNull() ?: return null
            val month = m.toIntOrNull() ?: return null
            val day = d.toIntOrNull() ?: return null
            if (year < 2000 || month !in 1..12 || day !in 1..31) return null
            return "$y-$m-$d" + "T" + time
        }

        /**
         * Reduz qualidade JPEG e dimensão progressivamente até caber em `maxBytes` (`300 KB` padrão).
         */
        fun selectCompressedBytes(
            initialWidth: Int,
            initialHeight: Int,
            maxDimensionPx: Int = CHECKIN_MAX_DIMENSION_PX,
            maxBytes: Int = CHECKIN_MAX_OUTPUT_BYTES,
            encode: (width: Int, height: Int, quality: Int) -> ByteArray,
        ): Triple<ByteArray, Int, Int>? {
            if (initialWidth <= 0 || initialHeight <= 0 || maxBytes <= 0) return null
            val dimensionSteps = listOf(maxDimensionPx, 840, 640)
                .filter { it in 1..maxDimensionPx }
                .distinct()
            val qualities = listOf(85, 75, 65, 55, 45)
            for (dim in dimensionSteps) {
                val (targetW, targetH) = computeTargetDimensions(initialWidth, initialHeight, dim)
                for (q in qualities) {
                    val bytes = encode(targetW, targetH, q)
                    if (bytes.size <= maxBytes) {
                        return Triple(bytes, targetW, targetH)
                    }
                }
            }
            return null
        }

        fun computeSampleSize(
            width: Int,
            height: Int,
            maxDimensionPx: Int = MAX_DIMENSION_PX,
        ): Int {
            if (width <= 0 || height <= 0 || maxDimensionPx <= 0) return 1
            var sampleSize = 1
            val halfWidth = width / 2
            val halfHeight = height / 2
            while (
                (halfWidth / sampleSize) >= maxDimensionPx &&
                (halfHeight / sampleSize) >= maxDimensionPx
            ) {
                sampleSize *= 2
            }
            if (sampleSize == 1 && max(width, height) > maxDimensionPx * 2) {
                sampleSize = 2
            }
            return sampleSize.coerceAtLeast(1)
        }

        fun computeTargetDimensions(
            width: Int,
            height: Int,
            maxDimensionPx: Int = MAX_DIMENSION_PX,
        ): Pair<Int, Int> {
            if (width <= 0 || height <= 0 || maxDimensionPx <= 0) return 1 to 1
            val longest = max(width, height)
            if (longest <= maxDimensionPx) return width to height
            val scale = maxDimensionPx.toDouble() / longest.toDouble()
            val targetW = (width * scale).roundToInt().coerceAtLeast(1)
            val targetH = (height * scale).roundToInt().coerceAtLeast(1)
            return targetW to targetH
        }
    }
}
