// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.yauncher.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import io.github.owbua.yauncher.data.AppColors
import io.github.owbua.yauncher.data.Backgrounds
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** The colour sets for the fixed wallpapers. */
fun presetColors(name: String): AppColors? = when (name) {
    Backgrounds.AURORA -> AppColors(Color(0xFF1FD1A5), Color(0xFF3B2F8F), Color(0xFF6A8CFF))
    Backgrounds.MIDNIGHT -> AppColors(Color(0xFF2B3A8C), Color(0xFF0E1230), Color(0xFF5C3B9E))
    Backgrounds.GRAPHITE -> AppColors(Color(0xFF5A5F6B), Color(0xFF1E2026), Color(0xFF8A8F99))
    Backgrounds.OCEAN -> AppColors(Color(0xFF0A84FF), Color(0xFF00334D), Color(0xFF30C8D6))
    Backgrounds.SUNSET -> AppColors(Color(0xFFFF6B4A), Color(0xFF4A1342), Color(0xFFFFB347))
    else -> null
}

/**
 * Soft, slowly drifting colour field ("mesh gradient") behind everything.
 * Uses plain radial gradients – no RenderEffect blur, which Fire OS 8
 * (Android 11 / API 30) does not support.
 *
 * @param dim 0 = full colour (top shelf visible), 1 = darker (browsing the grid)
 */
@Composable
fun AmbientBackground(colors: AppColors, dim: Float, animate: Boolean, modifier: Modifier = Modifier) {
    val spec = tween<Color>(durationMillis = 900)
    val c1 by animateColorAsState(muted(colors.primary), spec, label = "c1")
    val c2 by animateColorAsState(muted(colors.secondary), spec, label = "c2")
    val c3 by animateColorAsState(muted(colors.accent), spec, label = "c3")
    val dimA by animateFloatAsState(dim, tween(600), label = "dim")

    val t = if (animate) {
        val inf = rememberInfiniteTransition(label = "drift")
        val v by inf.animateFloat(
            0f, 1f,
            infiniteRepeatable(tween(48_000, easing = LinearEasing), RepeatMode.Restart),
            label = "t",
        )
        v
    } else 0.12f

    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val r = max(w, h)
        val a = (t * 2 * PI).toFloat()
        drawRect(Y.base)

        fun blob(color: Color, cx: Float, cy: Float, radius: Float, alpha: Float) {
            drawCircle(
                brush = Brush.radialGradient(
                    0f to color.copy(alpha = alpha),
                    0.55f to color.copy(alpha = alpha * 0.35f),
                    1f to Color.Transparent,
                    center = Offset(cx, cy),
                    radius = radius,
                ),
                radius = radius,
                center = Offset(cx, cy),
            )
        }

        blob(c2, w * (0.15f + 0.06f * cos(a)), h * (0.15f + 0.08f * sin(a)), r * 0.80f, 1f)
        blob(c1, w * (0.80f + 0.07f * sin(a * 2)), h * (0.18f + 0.07f * cos(a)), r * 0.62f, 0.95f)
        blob(c3, w * (0.45f + 0.10f * cos(a + 1.3f)), h * (0.62f + 0.06f * sin(a * 2 + 0.4f)), r * 0.48f, 0.55f)

        // Legibility: darken towards the bottom where the grid lives.
        drawRect(
            Brush.verticalGradient(
                0f to Color.Transparent,
                0.50f to Color.Black.copy(alpha = 0.15f),
                1f to Color.Black.copy(alpha = 0.65f),
            )
        )
        if (dimA > 0f) drawRect(Color.Black.copy(alpha = 0.40f * dimA))
    }
}

/** Pull colours towards a darker, calmer version so text stays readable. */
private fun muted(c: Color): Color = lerp(c, Color(0xFF0B0D12), 0.22f)
