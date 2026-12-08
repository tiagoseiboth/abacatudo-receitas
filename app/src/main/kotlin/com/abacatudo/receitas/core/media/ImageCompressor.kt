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
