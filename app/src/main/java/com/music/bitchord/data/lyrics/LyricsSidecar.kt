package com.music.bitchord.data.lyrics

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.music.bitchord.download.DownloadStore
import java.io.File

object LyricsSidecar {

    fun read(context: Context, audioUri: String?): String? {
        if (audioUri.isNullOrBlank()) return null
        val uri = Uri.parse(audioUri)
        return runCatching {
            if (uri.scheme == "file") {
                val file = uri.path?.let(::File) ?: return null
                val sidecar = File(file.parentFile, "${file.nameWithoutExtension}.lrc")
                if (sidecar.exists()) sidecar.readText() else null
            } else {
                readContent(context, uri)
            }
        }.getOrNull()
    }

    fun write(context: Context, audioUri: String?, text: String) {
        if (audioUri.isNullOrBlank() || text.isBlank()) return
        val uri = Uri.parse(audioUri)
        runCatching {
            if (uri.scheme == "file") {
                val file = uri.path?.let(::File) ?: return
                File(file.parentFile, "${file.nameWithoutExtension}.lrc").writeText(text)
            } else {
                writeContent(context, uri, text)
            }
        }
    }

    private fun readContent(context: Context, uri: Uri): String? {
        val base = DownloadStore.displayNameOf(context, uri)?.substringBeforeLast('.') ?: return null
        val relativePath = relativePathOf(context, uri) ?: return null
        val collection = MediaStore.Files.getContentUri("external")
        val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} = ?"
        val args = arrayOf("$base.lrc", relativePath)
        context.contentResolver.query(collection, arrayOf(MediaStore.MediaColumns._ID), selection, args, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return null
            val id = cursor.getLong(0)
            val lyricUri = Uri.withAppendedPath(collection, id.toString())
            context.contentResolver.openInputStream(lyricUri)?.bufferedReader()?.use { return it.readText() }
        }
        return null
    }

    private fun writeContent(context: Context, uri: Uri, text: String) {
        val base = DownloadStore.displayNameOf(context, uri)?.substringBeforeLast('.') ?: return
        val relativePath = relativePathOf(context, uri) ?: return
        val collection = MediaStore.Files.getContentUri("external")
        val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} = ?"
        val args = arrayOf("$base.lrc", relativePath)
        var targetUri: Uri? = null
        context.contentResolver.query(collection, arrayOf(MediaStore.MediaColumns._ID), selection, args, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                targetUri = Uri.withAppendedPath(collection, cursor.getLong(0).toString())
            }
        }
        if (targetUri == null) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "$base.lrc")
                put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            }
            targetUri = context.contentResolver.insert(collection, values)
        }
        targetUri?.let { u ->
            context.contentResolver.openOutputStream(u, "wt")?.use { it.write(text.toByteArray()) }
        }
    }

    private fun relativePathOf(context: Context, uri: Uri): String? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns.RELATIVE_PATH),
                null,
                null,
                null,
            )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        } else {
            uri.path?.let { File(it).parent }
        }
    }.getOrNull()
}
