// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.yauncher.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.CompositingStrategy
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.owbua.yauncher.Direction
import io.github.owbua.yauncher.LauncherState
import io.github.owbua.yauncher.R
import io.github.owbua.yauncher.data.AppEntry
import io.github.owbua.yauncher.data.AppRepository
import io.github.owbua.yauncher.data.InternalTile
import io.github.owbua.yauncher.data.Prefs
import kotlinx.coroutines.delay
import java.util.Date

private val SidePadding = 58.dp
private val GapX = 26.dp
private val RowGap = 22.dp
private val LabelSpace = 34.dp

/** Geometry of the grid for the current screen size and column count. */
private class GridMetrics(val cols: Int, val tileW: Dp, val tileH: Dp, val rowPitch: Dp, val shelfTop: Dp)

/*
 * Performance notes (Fire TV sticks are slow):
 *  - Focus lives in a State that only small, isolated readers observe
 *    (derivedStateOf per cell), so a D-pad press recomposes two tiles, not
 *    the whole grid.
 *  - Every animated value is read inside graphicsLayer / draw / offset
 *    lambdas, i.e. it re-draws but never re-composes.
 *  - Nothing animates while the user does nothing.
 */
@Composable
fun HomeScreen(state: LauncherState) {
    val prefs = state.prefs
    val apps = state.visibleApps
    val cols = prefs.columns.coerceIn(3, 7)
    val overlayOpen = state.menuFor != null || state.settingsOpen
    val requesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val focusedKey = remember { mutableStateOf<String?>(null) }
    val memory = remember { FocusMemory() }

    val focusedIndex = remember(apps) {
        derivedStateOf { apps.indexOfFirst { it.key == focusedKey.value }.coerceAtLeast(0) }
    }
    val focusedRow = remember(apps, cols) { derivedStateOf { focusedIndex.value / cols } }
    val row by focusedRow
    val onShelf = row == 0 && state.movingKey == null

    // Initial focus + "Home pressed on the home screen" → back to the first app.
    LaunchedEffect(state.loaded, state.resetSignal) {
        if (!state.loaded) return@LaunchedEffect
        val first = apps.firstOrNull() ?: return@LaunchedEffect
        focusWhenReady(requesters.getOrPut(first.key) { FocusRequester() }) { focusedKey.value != null }
    }
    // Put focus back on a tile whenever it could have been lost: an overlay
    // closed, the focused app was hidden/uninstalled, or a tile is being moved.
    // When the focused app disappears, its successor in the grid takes over.
    val keys = remember(apps) { apps.map { it.key } }
    LaunchedEffect(keys, overlayOpen, state.movingKey) {
        val old = memory.keys
        memory.keys = keys
        if (overlayOpen || keys.isEmpty()) return@LaunchedEffect
        val fk = focusedKey.value
        val lost = listOf(fk, memory.previous).firstOrNull { it != null && it in old && it !in keys }
        val target = state.movingKey
            ?: lost?.let { keys[old.indexOf(it).coerceIn(0, keys.lastIndex)] }
            ?: fk?.takeIf { it in keys }
            ?: keys.first()
        val before = memory.actual
        focusWhenReady(requesters.getOrPut(target) { FocusRequester() }) {
            // Done once our target has focus, or the user already moved on.
            memory.actual == target || (memory.actual != null && memory.actual != before)
        }
    }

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
        val m = remember(w, h, cols) {
            val tileW = (w - SidePadding * 2 - GapX * (cols - 1)) / cols
            val tileH = tileW * 9f / 16f
            GridMetrics(cols, tileW, tileH, tileH + LabelSpace + RowGap, h * 0.60f)
        }

        BackgroundLayer(prefs, apps, focusedIndex, dim = !onShelf)
        TopShelfLayer(apps, focusedIndex, visible = onShelf, shelfTop = m.shelfTop, screenWidth = w)

        // ---- Grid --------------------------------------------------------
        val density = LocalDensity.current
        val targetScroll = if (row == 0) 0.dp else -((m.shelfTop + m.rowPitch * row) - h * 0.36f)
        val scroll = animateFloatAsState(
            with(density) { targetScroll.toPx() },
            if (LocalReduceMotion.current) snap() else spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow),
            label = "scroll",
        )
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = scroll.value }
        ) {
            val moving = state.movingKey
            apps.forEachIndexed { index, app ->
                key(app.key) {
                    GridCell(
                        state = state,
                        app = app,
                        index = index,
                        m = m,
                        focusedKey = focusedKey,
                        focusedRow = focusedRow,
                        requester = requesters.getOrPut(app.key) { FocusRequester() },
                        moving = moving == app.key,
                        canFocus = !overlayOpen && (moving == null || moving == app.key),
                        onFocusChange = { has ->
                            if (!has) {
                                if (memory.actual == app.key) memory.actual = null
                            } else {
                                memory.actual = app.key
                                if (focusedKey.value != app.key) {
                                    memory.previous = focusedKey.value
                                    focusedKey.value = app.key
                                }
                            }
                        },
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

@Composable
private fun GridCell(
    state: LauncherState,
    app: AppEntry,
    index: Int,
    m: GridMetrics,
    focusedKey: State<String?>,
    focusedRow: State<Int>,
    requester: FocusRequester,
    moving: Boolean,
    canFocus: Boolean,
    onFocusChange: (Boolean) -> Unit,
) {
    val density = LocalDensity.current
    val row = index / m.cols
    val col = index % m.cols
    val target = with(density) {
        IntOffset(
            (SidePadding + (m.tileW + GapX) * col).roundToPx(),
            (m.shelfTop + m.rowPitch * row).roundToPx(),
        )
    }
    val pos = animateIntOffsetAsState(
        target,
        if (LocalReduceMotion.current) snap() else spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
        label = "pos",
    )
    // Only this cell's own facts are derived, so it recomposes only when they change.
    val isFocused by remember(app.key) { derivedStateOf { focusedKey.value == app.key } }
    val rowAlphaTarget by remember(row) {
        derivedStateOf {
            val fr = focusedRow.value
            if (row < fr - 1) 0f else if (row < fr) 0.45f else 1f
        }
    }
    val rowAlpha = animateFloatAsState(rowAlphaTarget, tween(260), label = "rowAlpha")

    AppTile(
        app = app,
        width = m.tileW,
        height = m.tileH,
        showLabelAlways = state.prefs.labelsAlways,
        moving = moving,
        canFocus = canFocus,
        focusRequester = requester,
        onFocusChange = onFocusChange,
        onClick = { coords -> state.open(app, coords?.boundsInWindow()) },
        onOptions = { state.menuFor = app },
        modifier = Modifier
            .offset { pos.value }
            .zIndex(if (isFocused || moving) 2f else 0f)
            .graphicsLayer {
                alpha = rowAlpha.value
                compositingStrategy = CompositingStrategy.ModulateAlpha
            },
    )
}

@Composable
private fun BackgroundLayer(prefs: Prefs, apps: List<AppEntry>, focusedIndex: State<Int>, dim: Boolean) {
    val focusedColors by remember(apps) { derivedStateOf { apps.getOrNull(focusedIndex.value)?.colors } }
    val colors = presetColors(prefs.background) ?: focusedColors ?: AppRepository.DEFAULT_COLORS
    AmbientBackground(colors = colors, dim = if (dim) 1f else 0f)
}

/**
 * The large artwork + title for the focused app of the first row. It follows
 * focus with a short delay (like tvOS) so fast scrolling does not churn it,
 * and cross-fades with plain alpha (no offscreen layers).
 */
@Composable
private fun TopShelfLayer(
    apps: List<AppEntry>,
    focusedIndex: State<Int>,
    visible: Boolean,
    shelfTop: Dp,
    screenWidth: Dp,
) {
    val target by remember(apps) { derivedStateOf { apps.getOrNull(focusedIndex.value) } }
    var shown by remember { mutableStateOf<AppEntry?>(null) }
    var previous by remember { mutableStateOf<AppEntry?>(null) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(target, visible) {
        if (!visible) return@LaunchedEffect
        val t = target ?: return@LaunchedEffect
        if (t.key == shown?.key) return@LaunchedEffect
        if (shown != null) delay(120)
        previous = shown
        shown = t
        fade.snapTo(0f)
        fade.animateTo(1f, tween(240))
        previous = null
    }
    val shelfAlpha = animateFloatAsState(if (visible) 1f else 0f, tween(260), label = "shelf")
    val hidden by remember { derivedStateOf { shelfAlpha.value == 0f } }
    if (hidden) return

    val density = LocalDensity.current
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = shelfAlpha.value
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
    ) {
        previous?.let { p ->
            ShelfContent(p, shelfTop, screenWidth, Modifier.graphicsLayer {
                alpha = 1f - fade.value
                compositingStrategy = CompositingStrategy.ModulateAlpha
            })
        }
        shown?.let { s ->
            ShelfContent(s, shelfTop, screenWidth, Modifier.graphicsLayer {
                alpha = fade.value
                compositingStrategy = CompositingStrategy.ModulateAlpha
                translationX = (1f - fade.value) * with(density) { 14.dp.toPx() }
            })
        }
    }
}

@Composable
private fun ShelfContent(a: AppEntry, shelfTop: Dp, screenWidth: Dp, modifier: Modifier) {
    val context = LocalContext.current
    val cardW = screenWidth * 0.36f
    val cardH = cardW * 9f / 16f
    val cardShape = remember(cardW) { RoundedCornerShape(cardW * 0.082f) }
    val density = LocalDensity.current
    Box(modifier.fillMaxSize()) {
        // Big artwork on the right, floating above the colour field.
        AppArtwork(
            a,
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = shelfTop - cardH - 56.dp, end = SidePadding)
                .size(cardW, cardH)
                .graphicsLayer {
                    shadowElevation = with(density) { 16.dp.toPx() }
                    shape = cardShape
                },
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
                remember(a.key) { subtitleFor(a, context) },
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

private class FocusMemory {
    var keys: List<String> = emptyList()
    var previous: String? = null
    /** Tile that really holds focus right now (null while focus is elsewhere). */
    var actual: String? = null
}

private fun subtitleFor(app: AppEntry, context: Context): String = when (app.internal) {
    InternalTile.SYSTEM_SETTINGS -> context.getString(R.string.subtitle_system_settings)
    InternalTile.YAUNCHER_SETTINGS -> context.getString(R.string.subtitle_yauncher_settings)
    null -> {
        val last = Prefs.raw(context).getLong("last_" + app.key, 0L)
        if (last <= 0L) context.getString(R.string.never_opened)
        else context.getString(
            R.string.last_opened,
            DateUtils.getRelativeTimeSpanString(last, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS),
        )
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
