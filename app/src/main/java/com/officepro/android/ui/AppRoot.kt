package com.officepro.android.ui

import androidx.activity.compose.BackHandler
import androidx.lifecycle.viewmodel.compose.viewModel
import com.officepro.android.ui.pdf.PdfScreen
import com.officepro.android.ui.slides.SlidesScreen
import com.officepro.android.ui.slides.SlidesViewModel
import com.officepro.android.ui.excel.ExcelScreen
import com.officepro.android.ui.excel.ExcelViewModel
import com.officepro.android.ui.word.WordScreen
import com.officepro.android.ui.word.WordViewModel
import com.officepro.android.ui.converter.ConverterScreen
import com.officepro.android.ui.scanner.rememberScanner
import com.officepro.android.ui.files.FilesScreen
import com.officepro.android.ui.files.FilesViewModel
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.officepro.android.ui.home.HomeScreen
import com.officepro.android.ui.theme.Navy
import kotlinx.coroutines.delay

private val tabs = listOf(
    "Home" to Icons.Default.Home, "Files" to Icons.Default.List, "Tools" to Icons.Default.Build,
    "Recent" to Icons.Default.DateRange, "Settings" to Icons.Default.Settings
)

@Composable
fun AppRoot() {
    var splash by rememberSaveable { mutableStateOf(true) }
    var tab by rememberSaveable { mutableIntStateOf(0) }

    if (splash) {
        val fade = remember { Animatable(0f) }
        LaunchedEffect(Unit) { fade.animateTo(1f); delay(900); splash = false }
        Box(Modifier.fillMaxSize().background(Navy), contentAlignment = Alignment.Center) {
            Column(Modifier.alpha(fade.value), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Office Pro", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold)
                Text("Dokumen Anda, satu ruang kerja", color = Color(0xFFBFD0E8))
                Spacer(Modifier.height(32.dp))
                CircularProgressIndicator(color = Color.White)
            }
        }
        return
    }

    val vm: FilesViewModel = viewModel()
    BackHandler(enabled = tab != 0) { tab = 0 }
    vm.message?.let { text ->
        AlertDialog(onDismissRequest = { vm.message = null }, title = { Text("Perhatian") }, text = { Text(text) },
            confirmButton = { TextButton(onClick = { vm.message = null }) { Text("Tutup") } })
    }

    vm.reading?.let { doc ->
        Surface(Modifier.fillMaxSize()) { key(doc.name) { PdfScreen(vm, doc) } }
        return
    }

    val scan = rememberScanner(vm)
    val word: WordViewModel = viewModel()
    val excel: ExcelViewModel = viewModel()
    val slides: SlidesViewModel = viewModel()
    vm.choosing?.let { doc ->
        AlertDialog(onDismissRequest = { vm.choosing = null }, title = { Text(doc.name) },
            text = {
                Column {
                    if (doc.file.extension.equals("docx", true))
                        TextButton(onClick = { vm.choosing = null; word.open(doc.file, vm) }) { Text("Edit sederhana di Office Pro") }
                    if (doc.file.extension.equals("xlsx", true))
                        TextButton(onClick = { vm.choosing = null; excel.open(doc.file, vm) }) { Text("Edit sederhana di Office Pro") }
                    if (doc.file.extension.equals("pptx", true))
                        TextButton(onClick = { vm.choosing = null; slides.open(doc.file, vm) }) { Text("Edit sederhana di Office Pro") }
                    TextButton(onClick = { vm.choosing = null; vm.openCollabora(doc) }) { Text("Buka di Collabora Office") }
                    TextButton(onClick = { vm.choosing = null; vm.openOther(doc) }) { Text("Aplikasi lain") }
                }
            },
            confirmButton = { TextButton(onClick = { vm.choosing = null }) { Text("Batal") } })
    }
    if (vm.needCollabora) AlertDialog(onDismissRequest = { vm.needCollabora = false },
        title = { Text("Collabora Office belum bisa dibuka") }, text = { Text("Pasang dulu aplikasi gratisnya, lalu coba lagi.") },
        confirmButton = { TextButton(onClick = { vm.needCollabora = false; vm.installCollabora() }) { Text("Pasang") } },
        dismissButton = { TextButton(onClick = { vm.needCollabora = false }) { Text("Batal") } })
    if (excel.active && vm.reading == null) {
        Surface(Modifier.fillMaxSize()) { ExcelScreen(excel, vm) }
        return
    }
    if (slides.active && vm.reading == null) {
        Surface(Modifier.fillMaxSize()) { SlidesScreen(slides, vm) }
        return
    }
    if (word.active && vm.reading == null) {
        Surface(Modifier.fillMaxSize()) { WordScreen(word, vm) }
        return
    }
    var converting by rememberSaveable { mutableStateOf(false) }
    if (converting && vm.reading == null) {
        Surface(Modifier.fillMaxSize()) { ConverterScreen(vm) { converting = false } }
        return
    }

    Scaffold(bottomBar = {
        NavigationBar {
            tabs.forEachIndexed { i, (label, icon) ->
                NavigationBarItem(
                    selected = tab == i, onClick = { tab = i },
                    icon = { Icon(icon, contentDescription = null) }, label = { Text(label, maxLines = 1) }
                )
            }
        }
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (tab == 0) HomeScreen({ tab = 4 }, vm.files, vm::open, { tab = 1 }, scan, { converting = true }, { word.open(null, vm) }, { excel.open(null, vm) }, { slides.open(null, vm) })
            else if (tab == 1 || tab == 3) FilesScreen(vm, recentOnly = tab == 3)
            else Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(tabs[tab].first, style = MaterialTheme.typography.headlineSmall)
                Text(if (tab == 4) "Pengaturan dibuat pada Fase 8." else "Alat PDF ada di pembaca: buka file PDF dari Files.")
                if (tab == 2) Button(onClick = scan) { Text("Scan dokumen") }
                if (tab == 2) Button(onClick = { converting = true }) { Text("Converter") }
                TextButton(onClick = { tab = 0 }) { Text("Kembali ke Home") }
            }
        }
    }
}
