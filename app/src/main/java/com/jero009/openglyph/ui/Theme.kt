package com.jero009.openglyph.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jero009.openglyph.R

// Nothing OS tokens (staged design reference): true black, white ink, grey secondaries,
// signal red only for destructive/warning. Dark only.
val Black = Color(0xFF000000)
val White = Color(0xFFFFFFFF)
val WindowGrey = Color(0xFFB1B3B3)
val SignalRed = Color(0xFFD71921)
val SurfaceAccent = Color(0xFF6FCF97)  // quiet live/ok accent, readable on the dark surface
val Surface = Color(0xFF1A1A1A)
val SurfaceHigh = Color(0xFF242424)
val Dim = Color(0x80FFFFFF)       // ink 50%
val Hairline = Color(0x14FFFFFF)  // ink 8%
val Tile = Color(0x0EFFFFFF)      // ink 5.5%
val MatrixWindow = Color(0xFF0B0B0B)  // glyph preview pane, a step darker than the canvas

val Geist = FontFamily(Font(R.font.geist_variable))
val GeistMono = FontFamily(Font(R.font.geist_mono_variable))
val Doto = FontFamily(Font(R.font.doto_variable))

/** Content cards, rows and grid tiles: exactly 8 dp (v2.13 redesign). */
val CardShape = RoundedCornerShape(8.dp)

/** Home cards (v2.1-alpha2): the bigger, softer Glyph-Toy-style corners. */
val BigCardShape = RoundedCornerShape(24.dp)
val PillShape = RoundedCornerShape(50)

/** Nothing motion: 140 ms micro, no bounce. */
const val MotionMs = 140

private val Type = Typography(
    displayLarge = TextStyle(fontFamily = Doto, fontWeight = FontWeight(500), fontSize = 44.sp),
    displayMedium = TextStyle(fontFamily = Doto, fontWeight = FontWeight(500), fontSize = 32.sp),
    headlineMedium = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Medium, fontSize = 28.sp),
    titleLarge = TextStyle(fontFamily = Geist, fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
    titleMedium = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Medium, fontSize = 16.sp),
    bodyLarge = TextStyle(fontFamily = Geist, fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = Geist, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Geist, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = 2.sp),
    labelMedium = TextStyle(fontFamily = GeistMono, fontWeight = FontWeight.Medium, fontSize = 13.sp),
    labelSmall = TextStyle(fontFamily = Geist, fontWeight = FontWeight.Medium, fontSize = 10.sp, letterSpacing = 1.2.sp),
)

@Composable
fun OpenGlyphTheme(content: @Composable () -> Unit) {
    // Nothing: primary controls invert (white fill, black ink), background is true black
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = White, onPrimary = Black,
            secondary = WindowGrey, onSecondary = Black,
            background = Black, onBackground = White,
            surface = Surface, onSurface = White,
            surfaceVariant = SurfaceHigh, onSurfaceVariant = Dim,
            outline = Hairline,
            error = SignalRed, onError = White,
            inverseSurface = White, inverseOnSurface = Black,
        ),
        typography = Type,
        content = content,
    )
}
