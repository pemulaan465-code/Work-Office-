package com.officepro.android.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.File

data class DocFile(val file: File, val favorite: Boolean, val download: Boolean, val openedAt: Long) {
    val name: String get() = file.name
}

class FileRepository(private val context: Context) {
    private val dir = File(context.filesDir, "docs").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("files", Context.MODE_PRIVATE)

    fun list(): List<DocFile> = dir.listFiles().orEmpty().filter { it.isFile && !it.name.startsWith(".") }.map {
        DocFile(it, prefs.getBoolean("fav:${it.name}", false), prefs.getBoolean("dl:${it.name}", false),
            prefs.getLong("open:${it.name}", 0))
    }

    fun import(uri: Uri, preferredName: String? = null): File {
        val resolver = context.contentResolver
        val original = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
        val name = (preferredName ?: original ?: "dokumen").replace(Regex("[/\\\\]"), "_").trimStart('.').ifBlank { "dokumen" }
        var target = File(dir, name)
        var i = 1
        while (target.exists()) target = File(dir, "(${i++}) $name")
        val temp = File.createTempFile(".impor", null, dir)
        try {
            val input = resolver.openInputStream(uri) ?: error("File tidak bisa dibaca")
            input.use { source -> temp.outputStream().use { source.copyTo(it) } }
            val same = File(dir, name)
            if (same.isFile && same.length() == temp.length() && digest(same).contentEquals(digest(temp))) target = same
            else check(temp.renameTo(target)) { "File tidak bisa disimpan" }
        } finally {
            temp.delete()
        }
        val download = uri.authority == "com.android.providers.downloads.documents" ||
            runCatching { DocumentsContract.getDocumentId(uri).startsWith("primary:Download") }.getOrDefault(false)
        if (download) prefs.edit().putBoolean("dl:${target.name}", true).apply()
        return target
    }

    private fun digest(file: File): ByteArray {
        val sha = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                sha.update(buffer, 0, read)
            }
        }
        return sha.digest()
    }

    fun toggleFavorite(doc: DocFile) = prefs.edit().putBoolean("fav:${doc.name}", !doc.favorite).apply()
    fun markOpened(doc: DocFile) = prefs.edit().putLong("open:${doc.name}", System.currentTimeMillis()).apply()
    fun delete(doc: DocFile): Boolean {
        val deleted = doc.file.delete()
        if (deleted) prefs.edit().remove("fav:${doc.name}").remove("dl:${doc.name}").remove("open:${doc.name}").apply()
        return deleted
    }
}
