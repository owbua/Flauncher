// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.owbua.flauncher.R

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

/** "Reduce motion" setting: animations snap instead of spring. */
val LocalReduceMotion = androidx.compose.runtime.staticCompositionLocalOf { false }

object Tones {
    val base = Color(0xFF07080C)
    val text = Color(0xFFF5F5F7)
    val textDim = Color(0xB3EBEBF5)
    val textFaint = Color(0x66EBEBF5)
    val glass = Color(0x2EFFFFFF)
    val glassStrong = Color(0x4DFFFFFF)
    val focus = Color(0xFFF5F5F7)
    val onFocus = Color(0xFF111114)
    val accent = Color(0xFF0A84FF)
    val positive = Color(0xFF30D158)
    val warning = Color(0xFFFF9F0A)
}

private val typography = Typography(
    displayLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 40.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 19.sp),
    titleMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 15.sp),
    bodyLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 15.sp),
    bodyMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 13.sp),
    labelLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 13.sp),
    labelMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 11.sp),
)

@Composable
fun FlauncherTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Tones.accent,
            background = Tones.base,
            surface = Tones.base,
            onBackground = Tones.text,
            onSurface = Tones.text,
        ),
        typography = typography,
        content = content,
    )
}
