package com.officepro.android.ui.converter

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.officepro.android.converter.Converter
import com.officepro.android.data.DocFile
import com.officepro.android.ui.files.FilesViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val modes = listOf("Gambar ke PDF", "PDF ke JPG", "PDF ke PNG")

class ConverterViewModel(app: Application) : AndroidViewModel(app) {
    var mode by mutableIntStateOf(0)
    var sources by mutableStateOf(listOf<Pair<Uri, String>>())
    var results by mutableStateOf(listOf<String>())
    var status by mutableStateOf("")
    var busy by mutableStateOf(false)

    fun choose(uris: List<Uri>) {
        sources = uris.map { uri ->
            val name = runCatching {
                getApplication<Application>().contentResolver
                    .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
            }.getOrNull()
            uri to (name ?: "File")
        }
        results = emptyList()
        status = ""
    }

    fun convert(onDone: () -> Unit) {
        val input = sources.map { it.first }
        val selected = mode
        if (input.isEmpty() || busy) return
        busy = true
        results = emptyList()
        viewModelScope.launch {
            val output = withContext(Dispatchers.IO) {
                try {
                    val engine = Converter(getApplication())
                    val progress: (Int) -> Unit = { status = "Memproses halaman $it" }
                    if (selected == 0) engine.imagesToPdf(input, progress)
                    else engine.pdfToImages(input.first(), selected == 2, progress)
                } catch (e: Throwable) {
                    null
                }
            }
            busy = false
            results = output?.map { it.name }.orEmpty()
            status = if (output == null) "Konversi gagal. File mungkin rusak, berkata sandi, atau terlalu besar."
                else "Selesai: ${output.size} file tersimpan di Files."
            onDone()
        }
    }
}

@Composable
fun ConverterScreen(files: FilesViewModel, onClose: () -> Unit) {
    val vm: ConverterViewModel = viewModel()
    val images = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        if (it.isNotEmpty()) vm.choose(it)
    }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) vm.choose(listOf(it))
    }
    BackHandler { onClose() }

    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onClose) { Text("Kembali") }
        Text("Converter", style = MaterialTheme.typography.headlineSmall)
        modes.forEachIndexed { i, label ->
            FilterChip(vm.mode == i, { vm.mode = i; vm.choose(emptyList()) }, { Text(label) }, enabled = !vm.busy)
        }
        Text("DOCX ke PDF belum tersedia karena mesin dokumen belum ada.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(enabled = !vm.busy, onClick = {
            if (vm.mode == 0) images.launch(arrayOf("image/jpeg", "image/png")) else pdf.launch(arrayOf("application/pdf"))
        }) { Text("Pilih file") }
        vm.sources.forEachIndexed { i, source ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${i + 1}. ${source.second}", Modifier.weight(1f))
                if (i > 0) TextButton(enabled = !vm.busy, onClick = {
                    vm.sources = vm.sources.toMutableList().apply { add(i - 1, removeAt(i)) }
                }) { Text("Naik") }
            }
        }
        Button(enabled = vm.sources.isNotEmpty() && !vm.busy, onClick = { vm.convert { files.refresh() } }) { Text("Konversi") }
        if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(vm.status)
        vm.results.forEach { name ->
            val doc: DocFile? = files.files.firstOrNull { it.name == name }
            if (doc != null) TextButton(onClick = { onClose(); files.open(doc) }) { Text("Buka $name") }
        }
    }
}
