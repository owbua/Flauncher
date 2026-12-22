// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import io.github.owbua.flauncher.data.AppColors
import io.github.owbua.flauncher.data.Backgrounds
import io.github.owbua.flauncher.data.TileArt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The colour sets for the fixed wallpapers. */
fun presetColors(name: String): AppColors? = when (name) {
    Backgrounds.AURORA -> AppColors(Color(0xFF1FD1A5), Color(0xFF3B2F8F), Color(0xFF6A8CFF))
    Backgrounds.MIDNIGHT -> AppColors(Color(0xFF2B3A8C), Color(0xFF0E1230), Color(0xFF5C3B9E))
    Backgrounds.GRAPHITE -> AppColors(Color(0xFF5A5F6B), Color(0xFF1E2026), Color(0xFF8A8F99))
    Backgrounds.OCEAN -> AppColors(Color(0xFF0A84FF), Color(0xFF00334D), Color(0xFF30C8D6))
    Backgrounds.SUNSET -> AppColors(Color(0xFFFF6B4A), Color(0xFF4A1342), Color(0xFFFFB347))
    else -> null
}

private fun DrawScope.drawBackdrop(img: ImageBitmap, alpha: Float) {
    drawImage(
        img,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(img.width, img.height),
        dstSize = IntSize(size.width.toInt(), size.height.toInt()),
        alpha = alpha,
        filterQuality = FilterQuality.Low,
    )
}

/**
 * Soft colour field behind everything. Rendered once per colour set into a
 * small bitmap ([TileArt.background]) and cross-faded on change, so a frame
 * costs one bitmap draw instead of several full-screen gradient shaders.
 * Updates are debounced: scrolling quickly through apps does not churn it.
 *
 * @param dim 0 = full colour (top shelf visible), 1 = darker (browsing the grid)
 */
@Composable
fun AmbientBackground(colors: AppColors, dim: Float, modifier: Modifier = Modifier) {
    var current by remember { mutableStateOf(TileArt.background(colors)) }
    var previous by remember { mutableStateOf<ImageBitmap?>(null) }
    val fade = remember { Animatable(1f) }

    LaunchedEffect(colors) {
        delay(180)
        val next = withContext(Dispatchers.Default) { TileArt.background(colors) }
        if (next === current) return@LaunchedEffect
        previous = current
        current = next
        fade.snapTo(0f)
        fade.animateTo(1f, tween(420))
        previous = null
    }
    val dimA by animateFloatAsState(dim, tween(350), label = "dim")

    Canvas(modifier.fillMaxSize()) {
        val prev = previous
        val f = fade.value
        if (prev != null && f < 1f) drawBackdrop(prev, 1f)
        drawBackdrop(current, if (prev != null) f else 1f)
        if (dimA > 0f) drawRect(Color.Black.copy(alpha = 0.40f * dimA))
    }
}

/** Fixed dark backdrop for full-screen pages (settings). */
@Composable
fun StaticBackdrop(modifier: Modifier = Modifier) {
    val img = remember { TileArt.background(presetColors(Backgrounds.GRAPHITE)!!) }
    Canvas(modifier.fillMaxSize()) {
        drawBackdrop(img, 1f)
        drawRect(Color.Black.copy(alpha = 0.40f))
    }
}
