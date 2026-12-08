package com.abacatudo.receitas.core.media

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID

/** Gerencia arquivos temporários de foto em `cacheDir/camera_temp/` com limpeza segura. */
object TempCameraFileHelper {

    private const val CAMERA_TEMP_DIR = "camera_temp"

    data class TempImageTarget(
        val file: File,
        val uri: Uri,
    )

    fun createTempImageUri(context: Context): TempImageTarget {
        val dir = File(context.cacheDir, CAMERA_TEMP_DIR).apply { mkdirs() }
        val file = File(dir, "capture_${UUID.randomUUID()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        return TempImageTarget(file = file, uri = uri)
    }

    fun deleteQuietly(file: File?) {
        runCatching {
            if (file != null && file.exists()) {
                file.delete()
            }
        }
    }

    fun clearOldTempFiles(context: Context) {
        runCatching {
            val dir = File(context.cacheDir, CAMERA_TEMP_DIR)
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { it.delete() }
            }
        }
    }
}
