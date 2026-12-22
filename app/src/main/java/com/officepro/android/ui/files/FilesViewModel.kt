package com.officepro.android.ui.files

import android.app.Application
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
