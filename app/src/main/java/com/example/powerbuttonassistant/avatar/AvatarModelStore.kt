package com.example.powerbuttonassistant.avatar

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException

data class ImportedAvatarModel(
    val webPath: String,
    val displayName: String,
)

object AvatarModelStore {
    private const val IMPORT_DIR = "avatar/imported"
    private val allowedExtensions = setOf("vrm", "glb", "gltf")

    fun importModel(context: Context, uri: Uri): ImportedAvatarModel {
        val displayName = displayName(context, uri)
        val extension = displayName.substringAfterLast('.', "").lowercase()
        if (extension !in allowedExtensions) {
            throw IOException("Unsupported avatar model: .$extension. Use .vrm, .glb, or self-contained .gltf")
        }

        val importDir = File(context.filesDir, IMPORT_DIR).apply { mkdirs() }
        val safeName = displayName
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "avatar.$extension" }
        val outputName = "${System.currentTimeMillis()}_$safeName"
        val output = File(importDir, outputName)

        context.contentResolver.openInputStream(uri)?.use { input ->
            output.outputStream().use { outputStream ->
                input.copyTo(outputStream)
            }
        } ?: throw IOException("Could not open selected model")

        return ImportedAvatarModel(
            webPath = "user-model/$outputName",
            displayName = displayName,
        )
    }

    fun openImportedFile(context: Context, requestedPath: String): java.io.InputStream? {
        val fileName = requestedPath.removePrefix("user-model/").substringAfterLast('/')
        if (fileName.isBlank()) return null
        val file = File(File(context.filesDir, IMPORT_DIR), fileName)
        if (!file.isFile) return null
        return file.inputStream()
    }

    private fun displayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) {
                    val name = cursor.getString(index)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null } ?: "avatar.vrm"
    }
}
