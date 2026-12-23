package com.officepro.android.ui.slides

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.officepro.android.document.PptxEngine
import com.officepro.android.document.Slide
import com.officepro.android.ui.files.FilesViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class SlidesViewModel(app: Application) : AndroidViewModel(app) {
    var active by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var dirty by mutableStateOf(false)
    var index by mutableIntStateOf(0)
    var slides by mutableStateOf(listOf(Slide(center = true)))
    private var target: File? = null
    private val dir = File(app.filesDir, "docs").apply { mkdirs() }

    fun open(source: File?, files: FilesViewModel) {
        if (busy) return
        if (active && dirty) { files.message = "Simpan atau tutup presentasi yang sedang diedit dulu."; return }
        busy = true
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                try { if (source == null) listOf(Slide(center = true)) else PptxEngine.load(source) }
                catch (e: Throwable) { null }
            }
            busy = false
            if (loaded == null) files.message = "PPTX tidak bisa dibaca. Coba Collabora Office."
            else {
                slides = loaded.ifEmpty { listOf(Slide(center = true)) }
                val base = source?.let { "${it.nameWithoutExtension} (edit)" } ?: "Presentasi"
                var i = 1
                var file = File(dir, "$base.pptx")
                while (file.exists()) file = File(dir, "$base (${++i}).pptx")
                target = file
                index = 0
                dirty = false
                active = true
            }
        }
    }

    fun edit(change: (Slide) -> Slide) {
        slides = slides.mapIndexed { i, s -> if (i == index) change(s) else s }
        dirty = true
    }

    fun add() {
        slides = slides.toMutableList().apply { add(index + 1, Slide()) }
        index++
        dirty = true
    }

    fun remove() {
        if (slides.size == 1) return
        slides = slides.filterIndexed { i, _ -> i != index }
        index = index.coerceAtMost(slides.lastIndex)
        dirty = true
    }

    fun move(by: Int) {
        val to = index + by
        if (to !in slides.indices) return
        slides = slides.toMutableList().apply { add(to, removeAt(index)) }
        index = to
        dirty = true
    }

    fun save(files: FilesViewModel) {
        val file = target ?: return
        val content = slides
        busy = true
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { runCatching { PptxEngine.save(file, content) }.isSuccess }
            busy = false
            if (saved && content == slides) dirty = false
            files.refresh()
            files.message = if (saved) "Disimpan sebagai ${file.name}" else "Gagal menyimpan."
        }
    }
}

@Composable
fun SlidesScreen(vm: SlidesViewModel, files: FilesViewModel) {
    var leaving by remember { mutableStateOf(false) }
    fun leave() { if (vm.dirty) leaving = true else vm.active = false }
    BackHandler { leave() }
    val slide = vm.slides[vm.index.coerceIn(0, vm.slides.lastIndex)]
    val align = if (slide.center) TextAlign.Center else TextAlign.Start

    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 12.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row {
            TextButton(onClick = { leave() }) { Text("Kembali") }
            Spacer(Modifier.weight(1f))
            Button(enabled = !vm.busy, onClick = { vm.save(files) }) { Text("Simpan") }
        }
        Text("Editor sederhana: hanya teks. Gambar, tema, dan animasi tidak dipertahankan.", style = MaterialTheme.typography.bodySmall)
        if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            vm.slides.forEachIndexed { i, s ->
                FilterChip(vm.index == i, { vm.index = i }, { Text("${i + 1}. ${s.title.take(12)}") })
            }
        }
        Column(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.White).border(1.dp, Color.Gray).padding(12.dp),
            verticalArrangement = if (slide.center) Arrangement.Center else Arrangement.Top) {
            BasicTextField(slide.title, { text -> vm.edit { it.copy(title = text) } }, Modifier.fillMaxWidth(),
                textStyle = TextStyle(color = Color.Black, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = align),
                decorationBox = { inner -> Box { if (slide.title.isEmpty()) Text("Ketuk untuk judul", color = Color.Gray); inner() } })
            Spacer(Modifier.height(8.dp))
            BasicTextField(slide.body, { text -> vm.edit { it.copy(body = text) } }, Modifier.fillMaxWidth(),
                textStyle = TextStyle(color = Color.Black, fontSize = 14.sp, textAlign = align),
                decorationBox = { inner -> Box { if (slide.body.isEmpty()) Text("Ketuk untuk isi", color = Color.Gray); inner() } })
        }
        Row {
            TextButton(onClick = { vm.add() }) { Text("Tambah slide") }
            TextButton(enabled = vm.slides.size > 1, onClick = { vm.remove() }) { Text("Hapus slide") }
        }
        Row {
            TextButton(enabled = vm.index > 0, onClick = { vm.move(-1) }) { Text("Geser maju") }
            TextButton(enabled = vm.index < vm.slides.lastIndex, onClick = { vm.move(1) }) { Text("Geser mundur") }
            TextButton(onClick = { vm.edit { it.copy(center = !it.center) } }) { Text("Ganti layout") }
        }
    }
    if (leaving) AlertDialog(onDismissRequest = { leaving = false }, title = { Text("Buang perubahan?") },
        text = { Text("Perubahan yang belum disimpan akan hilang.") },
        confirmButton = { TextButton(onClick = { vm.dirty = false; vm.active = false; leaving = false }) { Text("Buang") } },
        dismissButton = { TextButton(onClick = { leaving = false }) { Text("Batal") } })
}
