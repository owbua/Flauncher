// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.yauncher.ui

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.owbua.yauncher.R
import io.github.owbua.yauncher.data.AppEntry
import io.github.owbua.yauncher.data.InternalTile

val TileShape = RoundedCornerShape(12.dp)
const val FOCUS_SCALE = 1.14f

/** The picture of an app: its TV banner, or its icon on a colour field. */
@Composable
fun AppArtwork(app: AppEntry, modifier: Modifier = Modifier, iconSize: Dp = 52.dp) {
    Box(modifier, contentAlignment = Alignment.Center) {
        when {
            app.banner != null -> Image(
                bitmap = app.banner,
                contentDescription = app.label,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            app.internal != null -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(listOf(app.colors.accent, app.colors.primary, app.colors.secondary))
                        )
                )
                when (app.internal) {
                    InternalTile.SYSTEM_SETTINGS -> Icon(
                        Icons.Filled.Settings, contentDescription = app.label,
                        tint = Color(0xFF1C1C1E).copy(alpha = 0.85f), modifier = Modifier.size(iconSize * 1.15f),
                    )
                    InternalTile.YAUNCHER_SETTINGS -> Image(
                        painterResource(R.drawable.ic_launcher_foreground), contentDescription = app.label,
                        modifier = Modifier.size(iconSize * 2f),
                    )
                }
            }
            else -> {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Brush.linearGradient(listOf(app.colors.primary, app.colors.secondary)))
                )
                if (app.icon != null) {
                    Image(app.icon, contentDescription = app.label, modifier = Modifier.size(iconSize))
                }
            }
        }
    }
}

/**
 * One app in the grid. Behaves like a tvOS icon: lifts and grows when focused,
 * catches a soft specular highlight, gently "breathes" (fake parallax) while
 * focused, and wiggles while being moved.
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
    animate: Boolean,
    canFocus: Boolean,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onClick: (LayoutCoordinates?) -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var pressed by remember { mutableStateOf(false) }
    var longFired by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = when {
            pressed && !longFired -> 1.06f
            focused || moving -> FOCUS_SCALE
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
        label = "scale",
    )
    val lift by animateFloatAsState(if (focused || moving) 1f else 0f, tween(220), label = "lift")

    // Idle "parallax": a slow tilt + moving highlight while focused; wiggle while moving.
    // The infinite animations only exist while needed and are read inside
    // graphicsLayer, so unfocused tiles cost nothing per frame.
    val tiltActive = animate && focused && !moving
    val sway: State<Float>? = if (tiltActive) {
        rememberInfiniteTransition(label = "sway").animateFloat(
            -1f, 1f, infiniteRepeatable(tween(3200), RepeatMode.Reverse), label = "sway",
        )
    } else null
    val wiggle: State<Float>? = if (moving) {
        rememberInfiniteTransition(label = "wiggle").animateFloat(
            -1f, 1f, infiniteRepeatable(tween(130), RepeatMode.Reverse), label = "wiggle",
        )
    } else null
    val density = LocalDensity.current

    Column(
        modifier.size(width = width, height = height + 34.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(width, height)
                .onGloballyPositioned { coords = it }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    shadowElevation = with(density) { (22.dp * lift).toPx() }
                    shape = TileShape
                    clip = true
                    val sw = sway?.value ?: 0f
                    rotationY = sw * 2.2f
                    rotationX = -sw * 1.1f
                    cameraDistance = 14f * density.density
                    rotationZ = (wiggle?.value ?: 0f) * 1.6f
                }
                .focusRequester(focusRequester)
                .focusProperties { this.canFocus = canFocus }
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) onFocused()
                    if (!it.isFocused) { pressed = false; longFired = false }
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
                            if (!longFired && wasPressed) onClick(coords)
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
                .clip(TileShape),
        ) {
            AppArtwork(app, Modifier.fillMaxSize(), iconSize = height * 0.5f)
            // Specular highlight that drifts while focused.
            if (lift > 0f) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = lift
                            // The glare drifts opposite to the tilt.
                            translationX = -(sway?.value ?: 0f) * size.width * 0.12f
                            scaleX = 1.3f
                        }
                        .background(
                            Brush.linearGradient(
                                0f to Color.White.copy(alpha = 0.30f),
                                0.38f to Color.White.copy(alpha = 0.07f),
                                1f to Color.Transparent,
                            )
                        )
                )
            }
            // Thin inner rim, like the glass edge on tvOS icons.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.10f),
                            0.04f to Color.Transparent,
                            0.96f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.18f),
                        )
                    )
            )
        }
        val tileHeightPx = with(density) { height.toPx() }
        val labelAlpha by animateFloatAsState(
            if (focused || moving || showLabelAlways) 1f else 0f, tween(180), label = "label",
        )
        Text(
            text = app.label,
            style = MaterialTheme.typography.labelLarge,
            color = Y.text.copy(alpha = if (focused || moving) 1f else 0.75f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp)
                .graphicsLayer {
                    alpha = labelAlpha
                    // Follow the tile's growth so the label never sits under it.
                    translationY = (scale - 1f) * tileHeightPx / 2f
                },
        )
    }
}
