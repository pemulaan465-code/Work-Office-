package com.officepro.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.officepro.android.ui.AppRoot
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.officepro.android.ui.theme.OfficeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        PDFBoxResourceLoader.init(applicationContext)
        setContent { OfficeTheme { AppRoot() } }
    }
}
