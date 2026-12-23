package com.officepro.android.ui.excel

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.officepro.android.document.*
import com.officepro.android.ui.files.FilesViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class ExcelViewModel(app: Application) : AndroidViewModel(app) {
    var active by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var dirty by mutableStateOf(false)
    var selected by mutableStateOf(Pos(0, 0))
    var cells by mutableStateOf(mapOf<Pos, Cell>())
    var widths by mutableStateOf(mapOf<Int, Int>())
    private var target: File? = null
    private val dir = File(app.filesDir, "docs").apply { mkdirs() }

    fun open(source: File?, files: FilesViewModel) {
        if (busy) return
        if (active && dirty) { files.message = "Simpan atau tutup lembar yang sedang diedit dulu."; return }
        busy = true
        viewModelScope.launch {
            val sheet = withContext(Dispatchers.IO) {
                try { if (source == null) Sheet(emptyMap(), emptyMap()) else XlsxEngine.load(source) }
                catch (e: Throwable) { null }
            }
            busy = false
            if (sheet == null) files.message = "XLSX tidak bisa dibaca atau terlalu besar. Coba Collabora Office."
            else {
                cells = sheet.cells
                widths = sheet.widths
                val base = source?.let { "${it.nameWithoutExtension} (edit)" } ?: "Lembar"
                var i = 1
                var file = File(dir, "$base.xlsx")
                while (file.exists()) file = File(dir, "$base (${++i}).xlsx")
                target = file
                selected = Pos(0, 0)
                dirty = false
                active = true
            }
        }
    }

    fun type(input: String) {
        val format = cells[selected]?.format ?: 0
        cells = if (input.isEmpty()) cells - selected else cells + (selected to XlsxEngine.typed(input, format))
        dirty = true
    }

    fun format() {
        val cell = cells[selected] ?: return
        cells = cells + (selected to cell.copy(format = (cell.format + 1) % 4))
        dirty = true
    }

    fun resize(by: Int) {
        widths = widths + (selected.col to ((widths[selected.col] ?: 12) + by).coerceIn(5, 40))
        dirty = true
    }

    fun save(files: FilesViewModel) {
        val file = target ?: return
        val sheet = Sheet(cells, widths)
        busy = true
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { runCatching { XlsxEngine.save(file, sheet) }.isSuccess }
            busy = false
            if (saved && sheet == Sheet(cells, widths)) dirty = false
            files.refresh()
            files.message = if (saved) "Disimpan sebagai ${file.name}" else "Gagal menyimpan."
        }
    }
}

@Composable
private fun Box1(text: String, width: Int, chosen: Boolean, onClick: () -> Unit) {
    Text(text, Modifier.width((width * 8).dp).height(36.dp)
        .background(if (chosen) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
        .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 8.dp),
        maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun ExcelScreen(vm: ExcelViewModel, files: FilesViewModel) {
    var leaving by remember { mutableStateOf(false) }
    fun leave() { if (vm.dirty) leaving = true else vm.active = false }
    BackHandler { leave() }
    val scroll = rememberScrollState()
    val rows = maxOf(30, (vm.cells.keys.maxOfOrNull { it.row } ?: 0) + 6)
    val cols = maxOf(8, (vm.cells.keys.maxOfOrNull { it.col } ?: 0) + 3)

    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 8.dp)) {
        Row {
            TextButton(onClick = { leave() }) { Text("Kembali") }
            Spacer(Modifier.weight(1f))
            Button(enabled = !vm.busy, onClick = { vm.save(files) }) { Text("Simpan") }
        }
        Text("Editor sederhana: hanya lembar pertama. Grafik, warna, dan gabungan sel tidak dipertahankan.",
            style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(vm.cells[vm.selected]?.input ?: "", { vm.type(it) }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("fx ${vm.selected.name}") })
        Row {
            TextButton(onClick = { vm.format() }) { Text("Format angka") }
            TextButton(onClick = { vm.resize(-3) }) { Text("Sempitkan") }
            TextButton(onClick = { vm.resize(3) }) { Text("Lebarkan") }
        }
        if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Row(Modifier.horizontalScroll(scroll)) {
            Box1("", 6, false) {}
            repeat(cols) { c -> Box1(XlsxEngine.column(c), vm.widths[c] ?: 12, c == vm.selected.col) {} }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(rows) { r ->
                Row(Modifier.horizontalScroll(scroll)) {
                    Box1("${r + 1}", 6, r == vm.selected.row) {}
                    repeat(cols) { c ->
                        val pos = Pos(r, c)
                        Box1(XlsxEngine.show(vm.cells, pos), vm.widths[c] ?: 12, pos == vm.selected) { vm.selected = pos }
                    }
                }
            }
        }
    }
    if (leaving) AlertDialog(onDismissRequest = { leaving = false }, title = { Text("Buang perubahan?") },
        text = { Text("Perubahan yang belum disimpan akan hilang.") },
        confirmButton = { TextButton(onClick = { vm.dirty = false; vm.active = false; leaving = false }) { Text("Buang") } },
        dismissButton = { TextButton(onClick = { leaving = false }) { Text("Batal") } })
}
