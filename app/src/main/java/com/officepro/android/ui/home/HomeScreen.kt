package com.officepro.android.ui.home

import com.officepro.android.data.DocFile
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private data class Menu(val name: String, val mark: String, val color: Long, val phase: Int)

private val menus = listOf(
    Menu("Word", "W", 0xFF1F5AA6, 6), Menu("Excel", "X", 0xFF1D7A4A, 6), Menu("PowerPoint", "P", 0xFFB6532B, 6),
    Menu("PDF", "PDF", 0xFFAE2E3B, 3), Menu("Scanner", "SC", 0xFF5B4B9A, 4), Menu("Converter", "CV", 0xFF146C78, 5),
    Menu("Print", "PR", 0xFF4A5568, 7)
)

@Composable
fun HomeScreen(onSettings: () -> Unit, docs: List<DocFile>, onOpen: (DocFile) -> Unit, onFiles: () -> Unit, onScan: () -> Unit, onConvert: () -> Unit, onWord: () -> Unit, onExcel: () -> Unit, onSlides: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var info by remember { mutableStateOf<Pair<String, String>?>(null) }
    val shown = menus.filter { it.name.contains(query.trim(), ignoreCase = true) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Office Pro", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            IconButton(onClick = { info = "Profil" to "Office Pro dipakai tanpa akun. Dokumen tetap di HP Anda." }) {
                Icon(Icons.Default.Person, "Profil")
            }
            IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Pengaturan") }
        }
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("Cari menu atau dokumen") }, leadingIcon = { Icon(Icons.Default.Search, null) })
        if (shown.isEmpty()) Text("Menu tidak ditemukan.")
        shown.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { m ->
                    Card(onClick = { if (m.name == "PDF") onFiles() else if (m.name == "Scanner") onScan() else if (m.name == "Converter") onConvert() else if (m.name == "Word") onWord() else if (m.name == "Excel") onExcel() else if (m.name == "PowerPoint") onSlides() else if (m.phase == 6) info = m.name to "Impor file di Files, lalu ketuk untuk membukanya di Collabora Office. Editor sederhana belum tersedia." else info = m.name to "Fitur ini belum tersedia. Direncanakan pada Fase ${m.phase}." },
                        modifier = Modifier.weight(1f)) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Surface(color = Color(m.color), shape = RoundedCornerShape(10.dp)) {
                                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                                    Text(m.mark, color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(m.name, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Text("Dokumen terbaru", style = MaterialTheme.typography.titleMedium)
        val list = if (query.isBlank()) docs.filter { it.openedAt > 0 }.sortedByDescending { it.openedAt }.take(3)
            else docs.filter { it.name.contains(query.trim(), ignoreCase = true) }
        if (list.isEmpty()) Text("Belum ada dokumen untuk ditampilkan.")
        list.forEach { doc -> OutlinedButton({ onOpen(doc) }, Modifier.fillMaxWidth()) { Text(doc.name, maxLines = 1) } }
        TextButton(onClick = onFiles) { Text("Kelola dan impor dokumen") }
    }
    info?.let { (title, message) ->
        AlertDialog(onDismissRequest = { info = null }, title = { Text(title) }, text = { Text(message) },
            confirmButton = { TextButton(onClick = { info = null }) { Text("Tutup") } })
    }
}
