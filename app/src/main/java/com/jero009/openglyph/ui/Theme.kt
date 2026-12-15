package com.jero009.openglyph.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Black = Color(0xFF000000)
val White = Color(0xFFFFFFFF)
val WindowGrey = Color(0xFFB1B3B3)
val SignalRed = Color(0xFFD71921)

@Composable
fun OpenGlyphTheme(content: @Composable () -> Unit) {
    // Nothing: primary controls invert (white fill, black ink), background is true black
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = White, onPrimary = Black,
            background = Black, onBackground = White,
            surface = Color(0xFF1A1A1A), onSurface = White,
            outline = WindowGrey,
        ),
        typography = Typography(),
        content = content,
    )
}
