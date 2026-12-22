// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.owbua.flauncher.data.AppEntry

val TileShape = RoundedCornerShape(12.dp)
const val FOCUS_SCALE = 1.14f

private fun DrawScope.drawTile(app: AppEntry) {
    drawImage(
        app.tile,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(app.tile.width, app.tile.height),
        dstSize = IntSize(size.width.toInt(), size.height.toInt()),
        filterQuality = FilterQuality.Low,
    )
}

/** The picture of an app: its pre-rendered tile (rounded corners baked in). */
@Composable
fun AppArtwork(app: AppEntry, modifier: Modifier = Modifier) {
    Canvas(modifier) { drawTile(app) }
}

private val glare = Brush.linearGradient(
    0f to Color.White.copy(alpha = 0.26f),
    0.4f to Color.White.copy(alpha = 0.05f),
    1f to Color.Transparent,
)

/**
 * One app in the grid. Behaves like a tvOS icon: lifts, grows and catches a
 * soft highlight when focused, wiggles while being moved.
 *
 * Built for weak TV GPUs: the tile is one pre-rendered bitmap, no runtime
 * clipping, no animation runs while nothing changes, and all animated values
 * are read in the draw/layer phase so they never recompose the grid.
 *
 * OK = open, holding OK or pressing ☰ = options.
 */
@Composable
fun AppTile(
    app: AppEntry,
    width: Dp,
    height: Dp,
    showLabelAlways: Boolean,
    moving: Boolean,
    canFocus: Boolean,
    focusRequester: FocusRequester,
    onFocusChange: (Boolean) -> Unit,
    onClick: (LayoutCoordinates?) -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var pressed by remember { mutableStateOf(false) }
    var longFired by remember { mutableStateOf(false) }
    val active = focused || moving

    val scale = animateFloatAsState(
        targetValue = when {
            pressed && !longFired -> 1.07f
            active -> FOCUS_SCALE
            else -> 1f
        },
        animationSpec = if (LocalReduceMotion.current) snap() else spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "scale",
    )
    val lift = animateFloatAsState(if (active) 1f else 0f, tween(160), label = "lift")
    val wiggle: State<Float>? = if (moving) {
        rememberInfiniteTransition(label = "wiggle").animateFloat(
            -1f, 1f, infiniteRepeatable(tween(130), RepeatMode.Reverse), label = "wiggle",
        )
    } else null
    val density = LocalDensity.current
    val elevationPx = with(density) { 18.dp.toPx() }
    // Same corner radius as baked into the tile bitmap (TileArt), for the shadow outline.
    val shape = remember(width) { RoundedCornerShape(width * 0.082f) }
    val radiusPx = with(density) { (width * 0.082f).toPx() }

    Column(
        modifier.size(width = width, height = height + 34.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(width, height)
                .onGloballyPositioned { coords[0] = it }
                .graphicsLayer {
                    val s = scale.value
                    scaleX = s
                    scaleY = s
                    shadowElevation = elevationPx * lift.value
                    this.shape = shape
                    clip = false
                    rotationZ = (wiggle?.value ?: 0f) * 1.6f
                }
                .focusRequester(focusRequester)
                .focusProperties { this.canFocus = canFocus }
                .onFocusChanged {
                    focused = it.isFocused
                    if (!it.isFocused) { pressed = false; longFired = false }
                    onFocusChange(it.isFocused)
                }
                .onPreviewKeyEvent { ev ->
                    val code = ev.key.nativeKeyCode
                    val isOk = code == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
                        code == AndroidKeyEvent.KEYCODE_ENTER ||
                        code == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER ||
                        code == AndroidKeyEvent.KEYCODE_BUTTON_A
                    when {
                        moving -> false // HomeScreen handles keys while moving
                        isOk && ev.type == KeyEventType.KeyDown -> {
                            val native = ev.nativeKeyEvent
                            if (native.repeatCount == 0) {
                                pressed = true; longFired = false
                            } else if (!longFired && (native.isLongPress || native.repeatCount >= 8)) {
                                longFired = true; pressed = false
                                onOptions()
                            }
                            true
                        }
                        isOk && ev.type == KeyEventType.KeyUp -> {
                            val wasPressed = pressed
                            pressed = false
                            if (!longFired && wasPressed) onClick(coords[0]?.takeIf { it.isAttached })
                            longFired = false
                            true
                        }
                        code == AndroidKeyEvent.KEYCODE_MENU -> {
                            if (ev.type == KeyEventType.KeyUp) onOptions()
                            true
                        }
                        else -> false
                    }
                }
                .focusable()
                .drawBehind {
                    drawTile(app)
                    val l = lift.value
                    if (l > 0f) {
                        drawRoundRect(glare, cornerRadius = CornerRadius(radiusPx), alpha = l)
                    }
                },
        )
        if (active || showLabelAlways) {
            val labelAlpha = remember { Animatable(if (showLabelAlways) 1f else 0f) }
            LaunchedEffect(Unit) { labelAlpha.animateTo(1f, tween(160)) }
            val tileHeightPx = with(density) { height.toPx() }
            Text(
                text = app.label,
                style = MaterialTheme.typography.labelLarge,
                color = Tones.text.copy(alpha = if (active) 1f else 0.75f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp)
                    .graphicsLayer {
                        alpha = labelAlpha.value
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                        // Follow the tile's growth so the label never sits under it.
                        translationY = (scale.value - 1f) * tileHeightPx / 2f
                    },
            )
        }
    }
}
