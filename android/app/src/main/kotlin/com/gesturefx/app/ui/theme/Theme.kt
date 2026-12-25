package com.gesturefx.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val CyberCyan = Color(0xFF00E5FF)
val NeonMagenta = Color(0xFFFF2E88)
val SignalGold = Color(0xFFFFD166)
val ObsidianBg = Color(0xFF090C12)
val GlassSurface = Color(0xB3121826)
val EmeraldLive = Color(0xFF2EE688)

private val GestureFxDarkScheme = darkColorScheme(
    primary = CyberCyan,
    secondary = NeonMagenta,
    tertiary = SignalGold,
    background = ObsidianBg,
    surface = GlassSurface,
    onPrimary = Color.Black,
    onSecondary = Color.White,
    onBackground = Color.White,
    onSurface = Color.White
)

@Composable
fun GestureFxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GestureFxDarkScheme,
        content = content
    )
}
