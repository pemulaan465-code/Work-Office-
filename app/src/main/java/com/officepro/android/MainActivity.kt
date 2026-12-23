package com.officepro.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import com.officepro.android.ui.files.FilesViewModel
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.officepro.android.ui.AppRoot
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.officepro.android.ui.theme.OfficeTheme

class MainActivity : ComponentActivity() {
    private val vm: FilesViewModel by viewModels()

    private fun receive(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        intent.data?.let { vm.openExternal(it) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        PDFBoxResourceLoader.init(applicationContext)
        if (savedInstanceState == null) receive(intent)
        setContent { OfficeTheme { AppRoot() } }
    }
}
