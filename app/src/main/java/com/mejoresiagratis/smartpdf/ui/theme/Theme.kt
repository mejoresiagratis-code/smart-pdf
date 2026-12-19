package com.mejoresiagratis.smartpdf.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Teal = Color(0xFF0B5D63)
val AiAmber = Color(0xFFF2A33A)
val Review = Color(0xFFC46A00)
val EmptyRed = Color(0xFFB3261E)
val OkGreen = Color(0xFF2E7D32)
val ManualBlue = Color(0xFF1565C0)

private val Light = lightColorScheme(
    primary = Teal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB8ECEF),
    onPrimaryContainer = Color(0xFF002022),
    secondary = Color(0xFF4A6365),
    tertiary = AiAmber,
    error = EmptyRed,
)

private val Dark = darkColorScheme(
    primary = Color(0xFF82D3D9),
    onPrimary = Color(0xFF00363A),
    primaryContainer = Color(0xFF004F54),
    secondary = Color(0xFFB1CBCD),
    tertiary = AiAmber,
    error = Color(0xFFF2B8B5),
)

@Composable
fun SmartPdfTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
