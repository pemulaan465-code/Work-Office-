package com.officepro.android.ui.pdf

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke as LineStyle
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.officepro.android.data.DocFile
import com.officepro.android.pdf.*
import com.officepro.android.ui.files.FilesViewModel
import kotlinx.coroutines.*
import java.io.File

@Composable
fun PdfScreen(vm: FilesViewModel, doc: DocFile) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("bookmarks", Context.MODE_PRIVATE) }
    var page by remember { mutableIntStateOf(0) }
    var count by remember { mutableIntStateOf(0) }
    var image by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var tool by remember { mutableStateOf<Tool?>(null) }
    val strokes = remember { mutableStateListOf<Stroke>() }
    var current by remember { mutableStateOf(listOf<Offset>()) }
    var menu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf("") }
    var input by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<List<Int>?>(null) }
    var marks by remember { mutableStateOf(prefs.getStringSet(doc.name, emptySet())!!.toSet()) }

    LaunchedEffect(strokes.size) { vm.unsaved = strokes.isNotEmpty() }

    LaunchedEffect(page) {
        image = null
        try {
            val result = withContext(Dispatchers.IO) { PdfEngine.render(doc.file, page) }
            image = result.first
            count = result.second
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = "PDF tidak bisa dibuka. File mungkin rusak, berkata sandi, atau terlalu besar."
        }
    }

    fun run(block: () -> File) {
        busy = true
        scope.launch {
            try {
                val file = withContext(Dispatchers.IO) { block() }
                strokes.clear()
                vm.showSaved(file.name)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                vm.message = "Proses gagal. Periksa isi file dan ruang penyimpanan."
            }
            busy = false
        }
    }
    fun leave() { if (strokes.isEmpty()) vm.reading = null else dialog = "keluar" }
    fun open(name: String) { input = ""; found = null; dialog = name }
    BackHandler { if (!busy) leave() }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(enabled = !busy, onClick = { leave() }) { Text("Kembali") }
            Text(doc.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box {
                IconButton(enabled = !busy && count > 0, onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Alat PDF") }
                DropdownMenu(menu, { menu = false }) {
                    @Composable fun item(label: String, action: () -> Unit) =
                        DropdownMenuItem({ Text(label) }, { menu = false; action() })
                    item("Cari teks") { open("cari") }
                    item(if ("$page" in marks) "Hapus bookmark" else "Bookmark halaman ini") {
                        marks = if ("$page" in marks) marks - "$page" else marks + "$page"
                        prefs.edit().putStringSet(doc.name, marks).apply()
                    }
                    item("Daftar bookmark") { open("bookmark") }
                    item("Putar halaman") {
                        run { PdfEngine.edit(doc.file, strokes.toList(), "putar") { val p = it.getPage(page); p.rotation = (p.rotation + 90) % 360 } }
                    }
                    if (count > 1) item("Hapus halaman ini") { open("hapus") }
                    item("Pisahkan halaman") { open("pisah") }
                    item("Gabungkan PDF") { open("gabung") }
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Tool.entries.forEach { FilterChip(tool == it, { tool = if (tool == it) null else it }, { Text(it.label) }) }
            TextButton(enabled = strokes.isNotEmpty() && !busy, onClick = { strokes.removeAt(strokes.lastIndex) }) { Text("Urungkan") }
            TextButton(onClick = { zoom = (zoom - 0.5f).coerceAtLeast(1f) }) { Text("Perkecil") }
            TextButton(onClick = { zoom = (zoom + 0.5f).coerceAtMost(3f) }) { Text("Perbesar") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val width = maxWidth * zoom
            val bitmap = image
            if (error != null) Text(error!!, Modifier.padding(24.dp))
            else if (bitmap == null) CircularProgressIndicator(Modifier.align(Alignment.Center))
            else Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState(), enabled = tool == null)
                .horizontalScroll(rememberScrollState(), enabled = tool == null)) {
                Box(Modifier.width(width).aspectRatio(bitmap.width.toFloat() / bitmap.height)) {
                    Image(bitmap.asImageBitmap(), "Halaman ${page + 1}", Modifier.fillMaxSize())
                    Canvas(Modifier.fillMaxSize().pointerInput(tool, page, busy) {
                        val active = tool
                        if (active == null || busy) return@pointerInput
                        fun point(o: Offset) = Offset((o.x / size.width).coerceIn(0f, 1f), (o.y / size.height).coerceIn(0f, 1f))
                        detectDragGestures(
                            onDragStart = { current = listOf(point(it)) },
                            onDrag = { change, _ -> change.consume(); current = current + point(change.position) },
                            onDragEnd = { if (current.size > 1) strokes.add(Stroke(page, active, current)); current = emptyList() },
                            onDragCancel = { current = emptyList() }
                        )
                    }) {
                        val live = tool?.let { Stroke(page, it, current) }
                        (strokes.filter { it.page == page } + listOfNotNull(live)).forEach { s ->
                            if (s.points.size > 1) {
                                val path = Path()
                                s.points.forEachIndexed { i, p ->
                                    if (i == 0) path.moveTo(p.x * size.width, p.y * size.height)
                                    else path.lineTo(p.x * size.width, p.y * size.height)
                                }
                                val color = when (s.tool) {
                                    Tool.PEN -> Color(200, 30, 40)
                                    Tool.SIGN -> Color(11, 37, 69)
                                    Tool.HIGHLIGHT -> Color(255, 220, 0, 100)
                                }
                                drawPath(path, color, style = LineStyle(s.tool.width * size.width,
                                    cap = StrokeCap.Round, join = StrokeJoin.Round))
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            TextButton(enabled = page > 0 && !busy, onClick = { page-- }) { Text("Sebelum") }
            Text("${page + 1} / $count")
            TextButton(enabled = page < count - 1 && !busy, onClick = { page++ }) { Text("Berikut") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Button(enabled = strokes.isNotEmpty() && !busy, onClick = { run { PdfEngine.edit(doc.file, strokes.toList(), "edit") } }) { Text("Simpan") }
            OutlinedButton(enabled = !busy, onClick = {
                if (strokes.isEmpty()) vm.share(doc) else vm.message = "Simpan dulu agar coretan ikut dibagikan."
            }) { Text("Bagikan") }
        }
    }

    if (dialog.isNotEmpty()) AlertDialog(
        onDismissRequest = { dialog = "" },
        title = { Text(mapOf("cari" to "Cari teks", "bookmark" to "Bookmark", "pisah" to "Pisahkan halaman",
            "gabung" to "Gabungkan dengan", "hapus" to "Hapus halaman?", "keluar" to "Buang coretan?")[dialog] ?: "") },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                @Composable fun pages(list: List<Int>) = list.forEach { n ->
                    TextButton(onClick = { page = n; dialog = "" }) { Text("Halaman ${n + 1}") }
                }
                when (dialog) {
                    "cari" -> {
                        OutlinedTextField(input, { input = it }, singleLine = true, label = { Text("Kata") })
                        TextButton(enabled = input.isNotBlank() && !busy, onClick = {
                            busy = true
                            scope.launch {
                                found = withContext(Dispatchers.IO) { runCatching { PdfEngine.search(doc.file, input.trim()) }.getOrNull() }
                                if (found == null) vm.message = "Pencarian gagal."
                                busy = false
                            }
                        }) { Text("Cari") }
                        if (busy) CircularProgressIndicator()
                        found?.let { if (it.isEmpty()) Text("Tidak ditemukan. PDF hasil scan tidak punya teks.") else pages(it) }
                    }
                    "bookmark" -> if (marks.isEmpty()) Text("Belum ada bookmark.") else pages(marks.map { it.toInt() }.filter { it < count }.sorted())
                    "pisah" -> OutlinedTextField(input, { input = it }, singleLine = true, label = { Text("Contoh: 2-4 (dari $count)") })
                    "gabung" -> {
                        val others = vm.files.filter { it.file.extension.equals("pdf", true) && it.name != doc.name }
                        if (others.isEmpty()) Text("Impor PDF lain terlebih dulu.")
                        else if (strokes.isNotEmpty()) Text("Simpan coretan terlebih dulu.")
                        else others.forEach { other ->
                            TextButton(onClick = { dialog = ""; run { PdfEngine.merge(doc.file, other.file) } }) { Text(other.name) }
                        }
                    }
                    "hapus" -> Text("Halaman ${page + 1} dihapus pada salinan baru. File ini tetap utuh.")
                    "keluar" -> Text("Coretan yang belum disimpan akan hilang.")
                }
            }
        },
        confirmButton = {
            if (dialog in listOf("pisah", "hapus", "keluar")) TextButton(onClick = {
                val kind = dialog
                dialog = ""
                when (kind) {
                    "keluar" -> vm.reading = null
                    "hapus" -> run { PdfEngine.edit(doc.file, strokes.toList(), "hapus halaman") { it.removePage(page) } }
                    else -> {
                        val parts = input.split("-").map { it.trim().toIntOrNull() }
                        val from = parts.firstOrNull()
                        val to = parts.lastOrNull()
                        if (parts.size <= 2 && from != null && to != null && from in 1..to && to <= count)
                            run { PdfEngine.extract(doc.file, strokes.toList(), from, to) }
                        else vm.message = "Rentang halaman tidak valid."
                    }
                }
            }) { Text("Lanjut") }
        },
        dismissButton = { TextButton(onClick = { dialog = "" }) { Text("Tutup") } }
    )
}
