package com.thekoil.musya.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgBlack = Color(0xFF000000)
val SurfaceDark = Color(0xFF141416)
val SurfaceCard = Color(0xFF1C1C1E)
val ChipBg = Color(0xFF222224)
val TextMuted = Color(0xFF9A9AA0)
val AccentRed = Color(0xFFFF2D55)
val AccentWhite = Color(0xFFFFFFFF)

private val DarkColors = darkColorScheme(
    primary = AccentRed,
    onPrimary = Color.White,
    background = BgBlack,
    surface = SurfaceDark,
    surfaceVariant = SurfaceCard,
    onBackground = Color.White,
    onSurface = Color.White,
    onSurfaceVariant = TextMuted
)

@Composable
fun MusyaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkColors, content = content)
}