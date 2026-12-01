package com.kuntur.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Paleta tomada de las imágenes de la marca. */
object Palette {
    val Night = Color(0xFF02061A)
    val Surface = Color(0xFF0A1230)
    val SurfaceHigh = Color(0xFF111C45)
    val Neon = Color(0xFF2D8CFF)
    val Cyan = Color(0xFF29D3FF)
    val Yellow = Color(0xFFFFD60A)
    val Green = Color(0xFF19C45A)
    val Red = Color(0xFFFF4D5E)
    val Text = Color(0xFFEAF1FF)
    val Muted = Color(0xFF8FA3C7)
    val Outline = Color(0xFF1E2C5E)
}

@Composable
fun KunturTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = Palette.Neon,
        onPrimary = Color.White,
        secondary = Palette.Cyan,
        tertiary = Palette.Yellow,
        background = Palette.Night,
        onBackground = Palette.Text,
        surface = Palette.Surface,
        onSurface = Palette.Text,
        surfaceVariant = Palette.SurfaceHigh,
        onSurfaceVariant = Palette.Muted,
        outline = Palette.Outline,
        error = Palette.Red,
    )
    MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
}
