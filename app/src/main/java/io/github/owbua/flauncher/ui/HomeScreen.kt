// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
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
import io.github.owbua.flauncher.LauncherState
import io.github.owbua.flauncher.R
import io.github.owbua.flauncher.data.AppEntry
import io.github.owbua.flauncher.home.ObtainiumUpdates
import io.github.owbua.flauncher.home.UsageTracker
import io.github.owbua.flauncher.data.AppRepository
import io.github.owbua.flauncher.data.InternalTile
import io.github.owbua.flauncher.data.Prefs
import kotlinx.coroutines.delay
import java.util.Date

internal val SidePadding = 58.dp
private val GapX = 26.dp
private val RowGap = 22.dp
private val LabelSpace = 34.dp

/** Geometry of the grid for the current screen size and column count. [shelfTop] is where the first row starts. */
internal class GridMetrics(val cols: Int, val tileW: Dp, val tileH: Dp, val rowPitch: Dp, val shelfTop: Dp) {
    companion object {
        fun of(width: Dp, cols: Int, top: Dp): GridMetrics {
            val tileW = (width - SidePadding * 2 - GapX * (cols - 1)) / cols
            val tileH = tileW * 9f / 16f
            return GridMetrics(cols, tileW, tileH, tileH + LabelSpace + RowGap, top)
        }
    }
}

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
    val overlayOpen = state.overlayOpen
    val requesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val focusedKey = remember { mutableStateOf<String?>(null) }
    val memory = remember { FocusMemory() }

    val focusedIndex = remember(apps) {
        derivedStateOf { apps.indexOfFirst { it.key == focusedKey.value }.coerceAtLeast(0) }
    }
    val focusedRow = remember(apps, cols) { derivedStateOf { focusedIndex.value / cols } }
    val row by focusedRow
    val onShelf = row == 0 && state.movingKey == null

    // Put focus back on a tile whenever it could have been lost: an overlay
    // closed, the focused app was hidden/uninstalled, or a tile is being moved.
    // When the focused app disappears, its successor in the grid takes over.
    val keys = remember(apps) { apps.map { it.key } }
    val reset = state.resetSignal
    LaunchedEffect(keys, overlayOpen, state.movingKey, reset) {
        // While an overlay is open (a folder, say) the grid can change below it.
        // Compare with the grid from before, so a tile that went away hands focus on.
        if (overlayOpen) return@LaunchedEffect
        val old = memory.keys
        if (old != keys) {
            memory.keys = keys
            requesters.keys.retainAll(keys.toSet())
        }
        if (keys.isEmpty()) return@LaunchedEffect
        val fk = focusedKey.value
        val lost = listOf(fk, memory.previous).firstOrNull { it != null && it in old && it !in keys }
        // A reset takes priority over restoring focus when an overlay closes.
        val resetting = reset != memory.handledReset
        val target = if (resetting) keys.first() else state.movingKey
            ?: lost?.let { keys[old.indexOf(it).coerceIn(0, keys.lastIndex)] }
            ?: fk?.takeIf { it in keys }
            ?: keys.first()
        val before = memory.actual
        focusWhenReady(requesters.getOrPut(target) { FocusRequester() }) {
            // Done once our target has focus, or the user already moved on.
            memory.actual == target || (!resetting && memory.actual != null && memory.actual != before)
        }
        memory.handledReset = reset
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { ev -> moveKeys(state, ev.key.nativeKeyCode, ev.type) }
    ) {
        val w = maxWidth
        val h = maxHeight
        val m = remember(w, h, cols) { GridMetrics.of(w, cols, h * 0.60f) }

        // An open folder covers the shelf: let it fade out instead of showing through.
        val shelfShown = onShelf && state.openFolderId == null
        BackgroundLayer(prefs, apps, focusedIndex, dim = !shelfShown)
        TopShelfLayer(state, apps, focusedIndex, visible = shelfShown, shelfTop = m.shelfTop, screenWidth = w)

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

        StatusBar(
            state = state,
            canFocus = !overlayOpen && state.movingKey == null,
            showClock = prefs.showClock,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 20.dp, end = SidePadding - 8.dp),
        )

        if (state.movingKey != null && state.openFolderId == null) {
            Text(
                stringResource(R.string.hint_moving),
                style = MaterialTheme.typography.labelLarge,
                color = Tones.textDim,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 30.dp, start = SidePadding),
            )
        }

        if (state.loaded && apps.isEmpty()) {
            Text(
                stringResource(R.string.no_apps),
                style = MaterialTheme.typography.titleLarge,
                color = Tones.textDim,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

@Composable
internal fun GridCell(
    state: LauncherState,
    app: AppEntry,
    index: Int,
    m: GridMetrics,
    focusedKey: State<String?>,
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
            .zIndex(if (isFocused || moving) 2f else 0f),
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
    state: LauncherState,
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
        if (t.key == shown?.key) {
            shown = t // Same package, possibly new artwork after an update.
            return@LaunchedEffect
        }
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
            }
    ) {
        previous?.let { p ->
            ShelfContent(state, p, shelfTop, screenWidth, Modifier.graphicsLayer {
                alpha = 1f - fade.value
            })
        }
        shown?.let { s ->
            ShelfContent(state, s, shelfTop, screenWidth, Modifier.graphicsLayer {
                alpha = fade.value
                translationX = (1f - fade.value) * with(density) { 14.dp.toPx() }
            })
        }
    }
}

@Composable
private fun ShelfContent(state: LauncherState, a: AppEntry, shelfTop: Dp, screenWidth: Dp, modifier: Modifier) {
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
                color = Tones.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            val updates = ObtainiumUpdates.message
            val contents = a.folderId?.let { state.folderContents[it] }
            val lines = remember(a.key, state.resumeTick, updates, contents) {
                if (contents != null) folderLines(context, contents)
                else shelfLines(a, context, state.prefs.lastLaunched(a.key))
            }
            Text(
                lines.primary,
                style = MaterialTheme.typography.bodyLarge,
                color = if (lines.update) Tones.accent else Tones.textDim,
                maxLines = 2,
            )
            lines.details?.let {
                Spacer(Modifier.height(6.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.labelMedium,
                    color = Tones.textFaint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // Only until the options menu has been used once.
            if (!state.prefs.shelfHintDone) {
                Spacer(Modifier.height(18.dp))
                Text(
                    stringResource(R.string.hint_shelf),
                    style = MaterialTheme.typography.labelMedium,
                    color = Tones.textFaint,
                )
            }
        }
    }
}

private class FocusMemory {
    var handledReset = 0
    var keys: List<String> = emptyList()
    var previous: String? = null
    /** Tile that really holds focus right now (null while focus is elsewhere). */
    var actual: String? = null
}

/** "4 apps" and the names of the first few. */
private fun folderLines(context: Context, apps: List<AppEntry>): ShelfLines {
    val names = apps.take(4).joinToString(", ") { it.label } + if (apps.size > 4) ", …" else ""
    return ShelfLines(context.resources.getQuantityString(R.plurals.folder_apps, apps.size, apps.size), false, names)
}

private fun shelfLines(app: AppEntry, context: Context, last: Long): ShelfLines {
    val now = System.currentTimeMillis()
    return when (app.internal) {
        InternalTile.SYSTEM_SETTINGS -> ShelfLines(context.getString(R.string.subtitle_system_settings), false, null)
        InternalTile.FLAUNCHER_SETTINGS -> ShelfLines(context.getString(R.string.subtitle_flauncher_settings), false, null)
        null -> {
            val pkg = app.packageName
            val details = pkg?.let { detailsLine(context, it, now) }
            val updatedAt = pkg?.let {
                try { context.packageManager.getPackageInfo(it, 0).lastUpdateTime } catch (_: Exception) { null }
            } ?: app.lastUpdateTime
            if (ObtainiumUpdates.mentions(app.label, updatedAt)) {
                return ShelfLines(context.getString(R.string.update_available), true, details)
            }
            // Usage time where the Home service has measured it, else the last launch.
            val primary = pkg?.let { usageLine(context, UsageTracker.daily(context, it, now), now) }
                ?: if (last <= 0L) context.getString(R.string.never_opened)
                else context.getString(
                    R.string.last_opened,
                    DateUtils.getRelativeTimeSpanString(last, now, DateUtils.MINUTE_IN_MILLIS),
                )
            ShelfLines(primary, false, details)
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
    Text(text, style = MaterialTheme.typography.titleLarge, color = Tones.text.copy(alpha = 0.9f), modifier = modifier)
}
