// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private fun isOk(code: Int) = code == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
    code == AndroidKeyEvent.KEYCODE_ENTER || code == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER ||
    code == AndroidKeyEvent.KEYCODE_BUTTON_A

/**
 * Fires [onClick] on OK key-up – but only if the key-down also happened here.
 * That way the key-up of a long-press that opened a menu never "clicks" the
 * first menu entry.
 */
fun Modifier.okClick(onClick: () -> Unit): Modifier = composed {
    var down by remember { mutableStateOf(false) }
    onKeyEvent { ev ->
        if (!isOk(ev.key.nativeKeyCode)) return@onKeyEvent false
        when (ev.type) {
            KeyEventType.KeyDown -> if (ev.nativeKeyEvent.repeatCount == 0) down = true
            KeyEventType.KeyUp -> { if (down) onClick(); down = false }
        }
        true
    }
}

/**
 * A tvOS style list row / button: translucent glass when idle, bright white
 * pill with dark text when focused.
 */
@Composable
fun FocusRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    toggle: Boolean? = null,
    destructive: Boolean = false,
    focusRequester: FocusRequester? = null,
    enabled: Boolean = true,
    onMenu: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(if (focused) Tones.focus else Tones.glass, tween(140), label = "bg")
    val fg = if (focused) Tones.onFocus else Tones.text
    val scale by animateFloatAsState(if (focused) 1.03f else 1f, spring(0.7f, 500f), label = "s")
    Row(
        modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
            .onFocusChanged { focused = it.isFocused }
            .okClick { if (enabled) onClick() }
            .let { m -> if (onMenu != null) m.onKeyEvent { ev ->
                if (ev.key.nativeKeyCode != AndroidKeyEvent.KEYCODE_MENU) return@onKeyEvent false
                if (ev.type == KeyEventType.KeyUp) onMenu()
                true
            } else m }
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .focusable()
            .padding(horizontal = 20.dp, vertical = if (subtitle != null) 12.dp else 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = if (destructive && !focused) Color(0xFFFF6961) else fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Spacer(Modifier.height(3.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = fg.copy(alpha = 0.62f),
                    fontFamily = if (subtitle.startsWith("adb ")) FontFamily.Monospace else null,
                )
            }
        }
        if (value != null) {
            Spacer(Modifier.width(16.dp))
            Text(value, style = MaterialTheme.typography.titleMedium, color = fg.copy(alpha = 0.65f))
        }
        if (toggle != null) {
            Spacer(Modifier.width(16.dp))
            Switch(toggle, focused)
        }
    }
}

@Composable
private fun Switch(on: Boolean, focused: Boolean) {
    val track by animateColorAsState(
        when {
            on -> Tones.positive
            focused -> Color(0x33000000)
            else -> Color(0x33FFFFFF)
        }, tween(160), label = "track",
    )
    val knob by animateFloatAsState(if (on) 1f else 0f, spring(0.75f, 600f), label = "knob")
    Box(
        Modifier
            .size(46.dp, 28.dp)
            .clip(CircleShape)
            .background(track)
            .padding(3.dp)
    ) {
        Box(
            Modifier
                .graphicsLayer { translationX = knob * 18.dp.toPx() }
                .size(22.dp)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

@Composable
fun SectionHeader(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = Tones.textFaint,
        modifier = Modifier.padding(start = 20.dp, top = 22.dp, bottom = 8.dp),
    )
}

val ListSpacing = Arrangement.spacedBy(8.dp)

/**
 * Focuses [requester] once its node exists. Lazy lists attach their items a
 * frame or two after the first composition, so a plain requestFocus() in a
 * LaunchedEffect is often too early.
 */
suspend fun focusWhenReady(requester: FocusRequester, done: () -> Boolean = { false }) {
    repeat(15) {
        androidx.compose.runtime.withFrameNanos { }
        if (done()) return
        val ok = runCatching { requester.requestFocus(androidx.compose.ui.focus.FocusDirection.Enter) }.getOrDefault(false)
        if (ok) return
    }
}
