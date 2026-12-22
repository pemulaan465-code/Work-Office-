package com.officepro.android.ui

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
            if (tab == 0) HomeScreen(onSettings = { tab = 4 })
            else Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(tabs[tab].first, style = MaterialTheme.typography.headlineSmall)
                Text(if (tab == 4) "Pengaturan dibuat pada Fase 8." else if (tab == 2) "Alat dibuat mulai Fase 3." else "Pengelola file dibuat pada Fase 2.")
                TextButton(onClick = { tab = 0 }) { Text("Kembali ke Home") }
            }
        }
    }
}
