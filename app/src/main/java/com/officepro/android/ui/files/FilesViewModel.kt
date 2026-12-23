package com.officepro.android.ui.files

import android.app.Application
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.compose.runtime.*
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.officepro.android.data.DocFile
import com.officepro.android.data.FileRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FilesViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = FileRepository(app)
    var files by mutableStateOf(repo.list())
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)

    var reading by mutableStateOf<DocFile?>(null)

    fun showSaved(name: String) {
        reload()
        reading = files.firstOrNull { it.name == name }
        message = "Disimpan sebagai $name"
    }

    var scan by mutableStateOf<GmsDocumentScanningResult?>(null)
    var unsaved = false

    fun saveScan(asPdf: Boolean) {
        val result = scan ?: return
        scan = null
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        viewModelScope.launch {
            busy = true
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    if (asPdf) repo.import(result.pdf!!.uri, "Scan $stamp.pdf")
                    else result.pages!!.mapIndexed { i, page -> repo.import(page.imageUri, "Scan $stamp hal ${i + 1}.jpg") }
                }.isSuccess
            }
            reload()
            busy = false
            message = if (saved) "Hasil scan tersimpan di Files." else "Hasil scan gagal disimpan."
        }
    }

    fun openExternal(uri: Uri) {
        viewModelScope.launch {
            busy = true
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val saved = repo.import(uri)
                    if (saved.extension.equals("pdf", true)) saved
                    else File(saved.parentFile, "${saved.name}.pdf").also { check(!it.exists() && saved.renameTo(it)) }
                }.getOrNull()
            }
            reload()
            busy = false
            val doc = files.firstOrNull { it.name == file?.name }
            if (doc == null) message = "PDF tidak bisa dibuka."
            else if (reading != null && unsaved) message = "${doc.name} sudah diimpor. Simpan atau tutup dokumen ini dulu."
            else open(doc)
        }
    }

    var choosing by mutableStateOf<DocFile?>(null)
    var needCollabora by mutableStateOf(false)

    fun openCollabora(doc: DocFile) {
        val context = getApplication<Application>()
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", doc.file)
            val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(doc.file.extension.lowercase()) ?: "*/*"
            context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).setPackage("com.collabora.libreoffice")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION))
        }.onSuccess { repo.markOpened(doc); reload() }.onFailure { needCollabora = true }
    }

    fun installCollabora() {
        runCatching {
            getApplication<Application>().startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.collabora.libreoffice"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { message = "Cari Collabora Office di toko aplikasi." }
    }

    fun openOther(doc: DocFile) { if (send(doc, Intent.ACTION_VIEW)) { repo.markOpened(doc); reload() } }

    fun refresh() = reload()

    private fun reload() { files = repo.list() }

    fun import(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            busy = true
            val failed = withContext(Dispatchers.IO) { uris.count { runCatching { repo.import(it) }.isFailure } }
            reload()
            busy = false
            if (failed > 0) message = "$failed file gagal diimpor. Periksa ruang penyimpanan lalu coba lagi."
        }
    }

    fun favorite(doc: DocFile) { repo.toggleFavorite(doc); reload() }
    fun delete(doc: DocFile) { if (!repo.delete(doc)) message = "File gagal dihapus."; reload() }

    fun open(doc: DocFile) {
        if (doc.file.extension.equals("pdf", true)) { repo.markOpened(doc); reload(); reading = doc }
        else if (doc.file.extension.lowercase() in listOf("doc", "docx", "xls", "xlsx", "ppt", "pptx")) choosing = doc
        else if (send(doc, Intent.ACTION_VIEW)) { repo.markOpened(doc); reload() }
    }
    fun share(doc: DocFile) { send(doc, Intent.ACTION_SEND) }

    private fun send(doc: DocFile, action: String): Boolean = runCatching {
        val context = getApplication<Application>()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", doc.file)
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(doc.file.extension.lowercase()) ?: "*/*"
        val intent = Intent(action).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (action == Intent.ACTION_SEND) {
            intent.setType(type).putExtra(Intent.EXTRA_STREAM, uri)
            intent.clipData = android.content.ClipData.newRawUri("", uri)
        } else intent.setDataAndType(uri, type)
        val chooser = Intent.createChooser(intent, doc.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(chooser)
    }.onFailure { message = "Tidak ada aplikasi yang bisa memproses file ini." }.isSuccess
}
