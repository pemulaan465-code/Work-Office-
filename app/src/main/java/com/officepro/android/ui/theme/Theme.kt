package com.officepro.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Navy = Color(0xFF0B2545)
private val Light = lightColorScheme(
    primary = Navy, onPrimary = Color.White, secondaryContainer = Color(0xFFDCE5F1),
    background = Color(0xFFF3F5F8), surface = Color.White, surfaceContainer = Color.White
)
private val Dark = darkColorScheme(
    primary = Color(0xFFA9C4EB), onPrimary = Navy, secondaryContainer = Color(0xFF28466E),
    background = Color(0xFF0E141D), surface = Color(0xFF17202C), surfaceContainer = Color(0xFF17202C)
)

@Composable
fun OfficeTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
