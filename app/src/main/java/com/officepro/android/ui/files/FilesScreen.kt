package com.officepro.android.ui.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.text.format.DateFormat
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.officepro.android.data.DocFile

private class PickDocs(private val downloads: Boolean) : ActivityResultContracts.OpenMultipleDocuments() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).apply {
            if (downloads) putExtra(DocumentsContract.EXTRA_INITIAL_URI,
                Uri.parse("content://com.android.providers.downloads.documents/root/downloads"))
        }
}

private val tabs = listOf("Recent", "Documents", "Downloads", "Favorites")

@Composable
fun FilesScreen(vm: FilesViewModel, recentOnly: Boolean) {
    var chosen by rememberSaveable { mutableIntStateOf(1) }
    val tab = if (recentOnly) 0 else chosen
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf("Tanggal") }
    var grid by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<DocFile?>(null) }
    val picker = rememberLauncherForActivityResult(PickDocs(false)) { vm.import(it) }
    val downloadPicker = rememberLauncherForActivityResult(PickDocs(true)) { vm.import(it) }

    val matching = vm.files.filter {
        it.name.contains(query.trim(), ignoreCase = true) && when (tab) {
            0 -> it.openedAt > 0
            2 -> it.download
            3 -> it.favorite
            else -> true
        }
    }
    val shown = when {
        tab == 0 -> matching.sortedByDescending { it.openedAt }
        sort == "Nama" -> matching.sortedBy { it.name.lowercase() }
        sort == "Ukuran" -> matching.sortedByDescending { it.file.length() }
        else -> matching.sortedByDescending { it.file.lastModified() }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (recentOnly) "Terakhir dibuka" else "File saya", Modifier.padding(top = 16.dp),
            style = MaterialTheme.typography.headlineSmall)
        if (!recentOnly) ScrollableTabRow(selectedTabIndex = tab, edgePadding = 0.dp) {
            tabs.forEachIndexed { i, label -> Tab(tab == i, { chosen = i }, text = { Text(label) }) }
        }
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("Cari dokumen") }, leadingIcon = { Icon(Icons.Default.Search, null) })
        if (tab != 0) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Nama", "Tanggal", "Ukuran").forEach { FilterChip(sort == it, { sort = it }, { Text(it) }) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { grid = !grid }) { Text(if (grid) "Tampilan daftar" else "Tampilan grid") }
            Button(enabled = !vm.busy, onClick = {
                (if (tab == 2) downloadPicker else picker).launch(arrayOf("*/*"))
            }) { Text(if (tab == 2) "Impor dari Download" else "Impor dokumen") }
        }
        if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (shown.isEmpty()) Text("Belum ada dokumen di sini.")
        LazyVerticalGrid(GridCells.Fixed(if (grid) 2 else 1), Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.name }) { doc ->
                var menu by remember { mutableStateOf(false) }
                val context = LocalContext.current
                Card(onClick = { vm.open(doc) }) {
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(doc.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(Formatter.formatShortFileSize(context, doc.file.length()) + ", " +
                                DateFormat.getDateFormat(context).format(doc.file.lastModified()),
                                style = MaterialTheme.typography.bodySmall)
                            if (doc.favorite) Icon(Icons.Default.Star, "Favorit", Modifier.size(16.dp))
                        }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Menu file") }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text("Buka") }, { menu = false; vm.open(doc) })
                                DropdownMenuItem({ Text(if (doc.favorite) "Hapus favorit" else "Jadikan favorit") },
                                    { menu = false; vm.favorite(doc) })
                                DropdownMenuItem({ Text("Bagikan") }, { menu = false; vm.share(doc) })
                                DropdownMenuItem({ Text("Hapus") }, { menu = false; deleting = doc })
                            }
                        }
                    }
                }
            }
        }
    }
    deleting?.let { doc ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Hapus file?") },
            text = { Text("${doc.name} dihapus dari Office Pro. File asli di HP tidak ikut terhapus.") },
            confirmButton = { TextButton(onClick = { vm.delete(doc); deleting = null }) { Text("Hapus") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Batal") } })
    }
}
