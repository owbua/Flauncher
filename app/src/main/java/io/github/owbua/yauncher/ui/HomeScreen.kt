// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.yauncher.ui

import android.text.format.DateFormat
import android.text.format.DateUtils
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.owbua.yauncher.Direction
import io.github.owbua.yauncher.LauncherState
import io.github.owbua.yauncher.R
import io.github.owbua.yauncher.data.AppEntry
import io.github.owbua.yauncher.data.AppRepository
import io.github.owbua.yauncher.data.InternalTile
import kotlinx.coroutines.delay
import java.util.Date

private val SidePadding = 58.dp
private val GapX = 26.dp
private val RowGap = 22.dp
private val LabelSpace = 34.dp

@Composable
fun HomeScreen(state: LauncherState) {
    val prefs = state.prefs
    val apps = state.visibleApps
    val overlayOpen = state.menuFor != null || state.settingsOpen
    val requesters = remember { mutableStateMapOf<String, FocusRequester>() }
    var focusedKey by remember { mutableStateOf<String?>(null) }

    val focusedIndex = apps.indexOfFirst { it.key == focusedKey }.coerceAtLeast(0)
    val cols = prefs.columns.coerceIn(3, 7)
    val focusedRow = focusedIndex / cols
    val focusedApp = apps.getOrNull(focusedIndex)

    // Initial focus + "Home pressed on the home screen" → back to the first app.
    LaunchedEffect(state.loaded, state.resetSignal) {
        if (!state.loaded) return@LaunchedEffect
        val first = apps.firstOrNull() ?: return@LaunchedEffect
        delay(16)
        runCatching { requesters[first.key]?.requestFocus() }
    }
    // Put focus back on a tile whenever it could have been lost: an overlay
    // closed, the focused app was hidden/uninstalled, or a tile is being moved.
    // When the focused app disappears, its successor in the grid takes over.
    val memory = remember { FocusMemory() }
    val keys = apps.map { it.key }
    LaunchedEffect(keys, overlayOpen, state.movingKey) {
        val old = memory.keys
        memory.keys = keys
        if (overlayOpen || keys.isEmpty()) return@LaunchedEffect
        val lost = listOf(focusedKey, memory.previous).firstOrNull { it != null && it in old && it !in keys }
        val target = state.movingKey
            ?: lost?.let { keys[old.indexOf(it).coerceIn(0, keys.lastIndex)] }
            ?: focusedKey?.takeIf { it in keys }
            ?: keys.first()
        delay(16)
        runCatching { requesters[target]?.requestFocus() }
    }

    val bgColors = presetColors(prefs.background)
        ?: focusedApp?.colors ?: AppRepository.DEFAULT_COLORS

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { ev ->
                val moving = state.movingKey ?: return@onPreviewKeyEvent false
                val code = ev.key.nativeKeyCode
                val dir = when (code) {
                    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> Direction.LEFT
                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> Direction.RIGHT
                    AndroidKeyEvent.KEYCODE_DPAD_UP -> Direction.UP
                    AndroidKeyEvent.KEYCODE_DPAD_DOWN -> Direction.DOWN
                    else -> null
                }
                when {
                    dir != null -> {
                        if (ev.type == KeyEventType.KeyDown) state.move(moving, dir)
                        true
                    }
                    code == AndroidKeyEvent.KEYCODE_DPAD_CENTER || code == AndroidKeyEvent.KEYCODE_ENTER ||
                        code == AndroidKeyEvent.KEYCODE_BACK || code == AndroidKeyEvent.KEYCODE_MENU -> {
                        if (ev.type == KeyEventType.KeyUp) state.movingKey = null
                        true
                    }
                    else -> false
                }
            }
    ) {
        val w = maxWidth
        val h = maxHeight
        val tileW = (w - SidePadding * 2 - GapX * (cols - 1)) / cols
        val tileH = tileW * 9f / 16f
        val rowPitch = tileH + LabelSpace + RowGap
        val shelfTop = h * 0.60f
        val onShelf = focusedRow == 0 && state.movingKey == null

        AmbientBackground(
            colors = bgColors,
            dim = if (onShelf) 0f else 1f,
            animate = !prefs.reduceMotion,
        )

        // ---- Top shelf ---------------------------------------------------
        val shelfAlpha by animateFloatAsState(if (onShelf && focusedApp != null) 1f else 0f, tween(350), label = "shelf")
        if (focusedApp != null && shelfAlpha > 0.01f) {
            TopShelf(
                app = focusedApp,
                reduceMotion = prefs.reduceMotion,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = shelfAlpha },
                shelfTop = shelfTop,
                screenWidth = w,
            )
        }

        // ---- Grid --------------------------------------------------------
        val density = LocalDensity.current
        val targetScroll = if (focusedRow == 0) 0.dp else -((shelfTop + rowPitch * focusedRow) - h * 0.36f)
        val scroll by animateFloatAsState(
            with(density) { targetScroll.toPx() },
            spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow),
            label = "scroll",
        )

        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = scroll }
        ) {
            apps.forEachIndexed { index, app ->
                key(app.key) {
                    val row = index / cols
                    val col = index % cols
                    val target = with(density) {
                        IntOffset(
                            (SidePadding + (tileW + GapX) * col).roundToPx(),
                            (shelfTop + rowPitch * row).roundToPx(),
                        )
                    }
                    val pos by animateIntOffsetAsState(
                        target,
                        spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                        label = "pos",
                    )
                    val requester = requesters.getOrPut(app.key) { FocusRequester() }
                    val isFocused = focusedKey == app.key
                    // Rows that scrolled up under the clock fade away.
                    val rowAlpha = if (row < focusedRow - 1) 0f else if (row < focusedRow) 0.45f else 1f
                    val animatedRowAlpha by animateFloatAsState(rowAlpha, tween(300), label = "rowAlpha")
                    AppTile(
                        app = app,
                        width = tileW,
                        height = tileH,
                        showLabelAlways = prefs.labelsAlways,
                        moving = state.movingKey == app.key,
                        animate = !prefs.reduceMotion,
                        canFocus = !overlayOpen && (state.movingKey == null || state.movingKey == app.key),
                        focusRequester = requester,
                        onFocused = {
                            if (focusedKey != app.key) {
                                memory.previous = focusedKey
                                focusedKey = app.key
                            }
                        },
                        onClick = { coords ->
                            state.open(app, coords?.takeIf { it.isAttached }?.boundsInWindow())
                        },
                        onOptions = { state.menuFor = app },
                        modifier = Modifier
                            .offset { pos }
                            .zIndex(if (isFocused) 2f else if (row == focusedRow) 1f else 0f)
                            .graphicsLayer { alpha = animatedRowAlpha },
                    )
                }
            }
        }

        if (prefs.showClock) {
            Clock(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 26.dp, end = SidePadding)
            )
        }

        if (state.movingKey != null) {
            Text(
                stringResource(R.string.hint_moving),
                style = MaterialTheme.typography.labelLarge,
                color = Y.textDim,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 30.dp, start = SidePadding),
            )
        }

        if (state.loaded && apps.isEmpty()) {
            Text(
                stringResource(R.string.no_apps),
                style = MaterialTheme.typography.titleLarge,
                color = Y.textDim,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

private class FocusMemory {
    var keys: List<String> = emptyList()
    var previous: String? = null
}

@Composable
private fun TopShelf(
    app: AppEntry,
    reduceMotion: Boolean,
    shelfTop: androidx.compose.ui.unit.Dp,
    screenWidth: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    Box(modifier) {
        AnimatedContent(
            targetState = app,
            contentKey = { it.key },
            transitionSpec = {
                if (reduceMotion) fadeIn(tween(150)) togetherWith fadeOut(tween(150))
                else (fadeIn(tween(380, delayMillis = 60)) + slideInHorizontally(tween(420)) { it / 24 }) togetherWith
                    fadeOut(tween(220))
            },
            label = "shelf",
        ) { a ->
            Box(Modifier.fillMaxSize()) {
                val cardW = screenWidth * 0.36f
                val cardH = cardW * 9f / 16f
                // Big artwork on the right, floating above the colour field.
                AppArtwork(
                    a,
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = shelfTop - cardH - 56.dp, end = SidePadding)
                        .size(cardW, cardH)
                        .shadow(30.dp, RoundedCornerShapeLarge, clip = false)
                        .clip(RoundedCornerShapeLarge),
                    iconSize = cardH * 0.45f,
                )
                Column(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(start = SidePadding, top = shelfTop - cardH - 40.dp)
                        .width(screenWidth - cardW - SidePadding * 3),
                ) {
                    Spacer(Modifier.height(cardH * 0.22f))
                    Text(
                        a.label,
                        style = MaterialTheme.typography.displayLarge,
                        color = Y.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        subtitleFor(a, context),
                        style = MaterialTheme.typography.bodyLarge,
                        color = Y.textDim,
                        maxLines = 2,
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(
                        stringResource(R.string.hint_shelf),
                        style = MaterialTheme.typography.labelMedium,
                        color = Y.textFaint,
                    )
                }
            }
        }
    }
}

private val RoundedCornerShapeLarge = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)

private fun subtitleFor(app: AppEntry, context: android.content.Context): String {
    return when (app.internal) {
        InternalTile.SYSTEM_SETTINGS -> context.getString(R.string.subtitle_system_settings)
        InternalTile.YAUNCHER_SETTINGS -> context.getString(R.string.subtitle_yauncher_settings)
        null -> {
            val last = io.github.owbua.yauncher.data.Prefs.raw(context).getLong("last_" + app.key, 0L)
            if (last <= 0L) context.getString(R.string.never_opened)
            else context.getString(
                R.string.last_opened,
                DateUtils.getRelativeTimeSpanString(last, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS),
            )
        }
    }
}

@Composable
fun Clock(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val text by produceState(initialValue = "") {
        while (true) {
            val now = System.currentTimeMillis()
            value = DateFormat.getTimeFormat(context).format(Date(now))
            delay(60_000 - now % 60_000 + 50)
        }
    }
    Text(text, style = MaterialTheme.typography.titleLarge, color = Y.text.copy(alpha = 0.9f), modifier = modifier)
}
