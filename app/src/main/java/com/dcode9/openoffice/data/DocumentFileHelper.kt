package com.dcode9.openoffice.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

object DocumentFileHelper {

    private const val DOC_CACHE_DIR = "opened_docs"
    private const val MAX_CACHE_FILES = 15

    fun resolveRecord(context: Context, uri: Uri): DocumentRecord? {
        val cr = context.contentResolver
        val mimeType = cr.getType(uri).orEmpty()
        var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "Document"
        var sizeBytes = 0L

        if (uri.scheme == "file") {
            val f = File(uri.path ?: return null)
            displayName = f.name
            sizeBytes = f.length()
        } else {
            runCatching {
                cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) {
                            cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                        }
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            sizeBytes = cursor.getLong(sizeIdx)
                        }
                    }
                }
            }
        }

        val type = DocumentType.detect(displayName, mimeType) ?: return null
        return DocumentRecord(
            uriString = uri.toString(),
            displayName = displayName,
            type = type,
            sizeBytes = sizeBytes,
            lastOpenedMillis = System.currentTimeMillis(),
            mimeType = mimeType
        )
    }

    fun tryTakePersistablePermission(context: Context, uri: Uri) {
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
    }

    suspend fun materializeToLocalFile(context: Context, uri: Uri, displayName: String): File =
        withContext(Dispatchers.IO) {
            if (uri.scheme == "file") {
                val direct = File(uri.path ?: error("Invalid file URI"))
                if (direct.exists() && direct.canRead()) return@withContext direct
            }

            val cacheDir = File(context.cacheDir, DOC_CACHE_DIR).apply { mkdirs() }
            trimCacheIfNeeded(cacheDir)

            val ext = displayName.substringAfterLast('.', "bin").take(8)
            val hash = sha256Short(uri.toString())
            val outFile = File(cacheDir, "${hash}.$ext")

            context.contentResolver.openInputStream(uri)?.use { input ->
                outFile.outputStream().buffered(64 * 1024).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: error("Unable to open document stream. The file may have been moved or permission expired.")

            outFile
        }

    fun shareDocument(context: Context, file: File, record: DocumentRecord) {
        val shareUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val mime = record.mimeType.ifBlank {
            when (record.type) {
                DocumentType.PDF -> "application/pdf"
                DocumentType.WORD -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                DocumentType.EXCEL -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                DocumentType.POWERPOINT -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, shareUri)
            putExtra(Intent.EXTRA_SUBJECT, record.displayName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${record.displayName}"))
    }

    private fun trimCacheIfNeeded(dir: File) {
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        if (files.size > MAX_CACHE_FILES) {
            files.drop(MAX_CACHE_FILES).forEach { it.delete() }
        }
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }
}
