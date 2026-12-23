package com.officepro.android.ui.word

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.officepro.android.document.DocxEngine
import com.officepro.android.document.Para
import com.officepro.android.ui.files.FilesViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class WordViewModel(app: Application) : AndroidViewModel(app) {
    var active by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var dirty by mutableStateOf(false)
    var selected by mutableIntStateOf(0)
    val paras = mutableStateListOf<Para>()
    private var target: File? = null
    private val dir = File(app.filesDir, "docs").apply { mkdirs() }

    private fun free(base: String, ext: String): File {
        var i = 1
        var file = File(dir, "$base.$ext")
        while (file.exists()) file = File(dir, "$base (${++i}).$ext")
        return file
    }

    fun open(source: File?, files: FilesViewModel) {
        if (busy) return
        if (active && dirty) { files.message = "Simpan atau tutup dokumen yang sedang diedit dulu."; return }
        busy = true
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching { if (source == null) emptyList() else DocxEngine.load(source) }.getOrNull()
            }
            busy = false
            if (loaded == null) files.message = "DOCX tidak bisa dibaca."
            else {
                paras.clear()
                paras.addAll(loaded.ifEmpty { listOf(Para()) })
                target = free(source?.let { "${it.nameWithoutExtension} (edit)" } ?: "Dokumen", "docx")
                selected = 0
                dirty = false
                active = true
            }
        }
    }

    fun change(block: (Para) -> Para) {
        if (selected in paras.indices) { paras[selected] = block(paras[selected]); dirty = true }
    }

    fun save(files: FilesViewModel, asPdf: Boolean) {
        val docx = target ?: return
        val content = paras.toList()
        busy = true
        viewModelScope.launch {
            val output = withContext(Dispatchers.IO) {
                runCatching {
                    if (asPdf) free(docx.nameWithoutExtension, "pdf").also { DocxEngine.exportPdf(it, content) }
                    else docx.also { DocxEngine.save(it, content) }
                }.getOrNull()
            }
            busy = false
            files.refresh()
            if (output == null) files.message = "Gagal menyimpan. Periksa ruang penyimpanan."
            else if (asPdf) files.showSaved(output.name)
            else {
                if (content == paras.toList()) dirty = false
                files.message = "Disimpan sebagai ${output.name}"
            }
        }
    }
}

@Composable
fun WordScreen(vm: WordViewModel, files: FilesViewModel) {
    var leaving by remember { mutableStateOf(false) }
    fun leave() { if (vm.dirty) leaving = true else vm.active = false }
    BackHandler { leave() }
    val current = vm.paras.getOrNull(vm.selected) ?: Para()

    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { leave() }) { Text("Kembali") }
            Spacer(Modifier.weight(1f))
            Button(enabled = !vm.busy, onClick = { vm.save(files, false) }) { Text("Simpan") }
            OutlinedButton(enabled = !vm.busy, onClick = { vm.save(files, true) }) { Text("Ke PDF") }
        }
        Text("Editor sederhana: gambar, tabel, header, dan gaya campuran tidak dipertahankan.",
            style = MaterialTheme.typography.bodySmall)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(current.bold, { vm.change { it.copy(bold = !it.bold) } }, { Text("B") })
            FilterChip(current.italic, { vm.change { it.copy(italic = !it.italic) } }, { Text("I") })
            FilterChip(current.underline, { vm.change { it.copy(underline = !it.underline) } }, { Text("U") })
            TextButton(onClick = { vm.change { it.copy(size = (it.size - 2).coerceAtLeast(8)) } }) { Text("A−") }
            TextButton(onClick = { vm.change { it.copy(size = (it.size + 2).coerceAtMost(48)) } }) { Text("A+") }
            listOf("left" to "Kiri", "center" to "Tengah", "right" to "Kanan", "both" to "Rata").forEach { (value, label) ->
                FilterChip(current.align == value, { vm.change { it.copy(align = value) } }, { Text(label) })
            }
            TextButton(onClick = { vm.change { it.copy(text = "• " + it.text) } }) { Text("Butir") }
        }
        if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(Modifier.weight(1f)) {
            itemsIndexed(vm.paras) { i, p ->
                BasicTextField(p.text, { vm.paras[i] = p.copy(text = it); vm.dirty = true },
                    Modifier.fillMaxWidth().padding(vertical = 6.dp).onFocusChanged { if (it.isFocused) vm.selected = i },
                    textStyle = TextStyle(
                        color = MaterialTheme.colorScheme.onBackground, fontSize = p.size.sp, lineHeight = (p.size * 1.4f).sp,
                        fontWeight = if (p.bold) FontWeight.Bold else FontWeight.Normal,
                        fontStyle = if (p.italic) FontStyle.Italic else FontStyle.Normal,
                        textDecoration = if (p.underline) TextDecoration.Underline else TextDecoration.None,
                        textAlign = when (p.align) { "center" -> TextAlign.Center; "right" -> TextAlign.End
                            "both" -> TextAlign.Justify; else -> TextAlign.Start }),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary))
                HorizontalDivider()
            }
        }
        Row {
            TextButton(onClick = {
                vm.selected = (vm.selected + 1).coerceAtMost(vm.paras.size)
                vm.paras.add(vm.selected, Para()); vm.dirty = true
            }) { Text("Tambah paragraf") }
            TextButton(enabled = vm.paras.size > 1, onClick = {
                vm.paras.removeAt(vm.selected.coerceIn(0, vm.paras.lastIndex))
                vm.selected = vm.selected.coerceIn(0, vm.paras.lastIndex); vm.dirty = true
            }) { Text("Hapus paragraf") }
        }
    }
    if (leaving) AlertDialog(onDismissRequest = { leaving = false }, title = { Text("Buang perubahan?") },
        text = { Text("Perubahan yang belum disimpan akan hilang.") },
        confirmButton = { TextButton(onClick = { vm.dirty = false; vm.active = false; leaving = false }) { Text("Buang") } },
        dismissButton = { TextButton(onClick = { leaving = false }) { Text("Batal") } })
}
