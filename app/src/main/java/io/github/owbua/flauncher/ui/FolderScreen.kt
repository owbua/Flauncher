// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher.ui

import android.app.AlertDialog
import android.text.InputType
import android.view.KeyEvent as AndroidKeyEvent
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.owbua.flauncher.Direction
import io.github.owbua.flauncher.LauncherState
import io.github.owbua.flauncher.R
import io.github.owbua.flauncher.data.AppEntry
import io.github.owbua.flauncher.data.Folder

private val FolderTop = 132.dp

/**
 * The apps of one folder, over the dimmed home screen – like an opened tvOS
 * folder. Same tiles, keys and options as the home grid; Back closes it.
 */
@Composable
fun FolderScreen(state: LauncherState, folderId: String, hidden: Boolean) {
    val folder = state.folder(folderId)
    val apps = state.folderContents[folderId].orEmpty()
    // The last app went away (moved out, hidden, uninstalled): close the folder.
    LaunchedEffect(folder == null || apps.isEmpty()) {
        if ((folder == null || apps.isEmpty()) && state.openFolderId == folderId) state.openFolderId = null
    }
    if (folder == null) return

    val overlayOpen = hidden || state.menuFor != null || state.pickFolderFor != null || state.renameFolderId != null
    val cols = state.prefs.columns.coerceIn(3, 7)
    val requesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val focusedKey = remember { mutableStateOf<String?>(null) }
    val memory = remember { FolderFocus() }
    val keys = remember(apps) { apps.map { it.key } }

    LaunchedEffect(keys, overlayOpen, state.movingKey) {
        if (overlayOpen || keys.isEmpty()) return@LaunchedEffect
        val old = memory.keys
        memory.keys = keys
        requesters.keys.retainAll(keys.toSet())
        val fk = focusedKey.value
        val target = state.movingKey?.takeIf { it in keys }
            ?: fk?.takeIf { it in keys }
            ?: fk?.takeIf { it in old }?.let { keys[old.indexOf(it).coerceIn(0, keys.lastIndex)] }
            ?: keys.first()
        val before = memory.actual
        focusWhenReady(requesters.getOrPut(target) { FocusRequester() }) {
            memory.actual == target || (memory.actual != null && memory.actual != before)
        }
    }

    val focusedIndex = remember(apps) {
        derivedStateOf { apps.indexOfFirst { it.key == focusedKey.value }.coerceAtLeast(0) }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = if (hidden) 0f else 1f }
            .background(Color.Black.copy(alpha = 0.88f))
            .onPreviewKeyEvent { ev -> moveKeys(state, ev.key.nativeKeyCode, ev.type) }
    ) {
        val m = remember(maxWidth, cols) { GridMetrics.of(maxWidth, cols, FolderTop) }
        val row by remember(apps, cols) { derivedStateOf { focusedIndex.value / cols } }
        val density = LocalDensity.current
        // Keep the focused row on screen; the first two rows need no scrolling.
        val targetScroll = if (row <= 1) 0f else with(density) { -(m.rowPitch * (row - 1)).toPx() }
        val scroll = animateFloatAsState(
            targetScroll,
            if (LocalReduceMotion.current) snap() else spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow),
            label = "folderScroll",
        )
        Box(Modifier.fillMaxSize().graphicsLayer { translationY = scroll.value }) {
            Text(
                folder.name,
                style = MaterialTheme.typography.displayLarge,
                color = Tones.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 40.dp, start = SidePadding, end = SidePadding),
            )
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
                                focusedKey.value = app.key
                            }
                        },
                    )
                }
            }
        }
        if (state.movingKey != null && state.movingKey in keys) {
            Text(
                stringResource(R.string.hint_moving),
                style = MaterialTheme.typography.labelLarge,
                color = Tones.textDim,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 30.dp, start = SidePadding),
            )
        }
    }
}

private class FolderFocus {
    var keys: List<String> = emptyList()
    var actual: String? = null
}

/** D-pad moves the app being moved, OK / Back / ☰ end moving. Shared by the home grid and folders. */
internal fun moveKeys(state: LauncherState, code: Int, type: KeyEventType): Boolean {
    val moving = state.movingKey ?: return false
    val dir = when (code) {
        AndroidKeyEvent.KEYCODE_DPAD_LEFT -> Direction.LEFT
        AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> Direction.RIGHT
        AndroidKeyEvent.KEYCODE_DPAD_UP -> Direction.UP
        AndroidKeyEvent.KEYCODE_DPAD_DOWN -> Direction.DOWN
        else -> null
    }
    return when {
        dir != null -> {
            if (type == KeyEventType.KeyDown) state.move(moving, dir)
            true
        }
        code == AndroidKeyEvent.KEYCODE_DPAD_CENTER || code == AndroidKeyEvent.KEYCODE_ENTER ||
            code == AndroidKeyEvent.KEYCODE_BACK || code == AndroidKeyEvent.KEYCODE_MENU -> {
            if (type == KeyEventType.KeyUp) state.movingKey = null
            true
        }
        else -> false
    }
}

/** A small centred panel with the app's artwork on the left and a list on the right. */
@Composable
private fun Panel(app: AppEntry?, title: String, content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.70f)),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .clip(RoundedCornerShape(30.dp))
                .background(Color(0xFF1C1C1E))
                .padding(36.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (app != null) AppArtwork(app, Modifier.size(320.dp, 180.dp))
                Spacer(Modifier.height(18.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Tones.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(320.dp),
                )
            }
            Spacer(Modifier.width(36.dp))
            Box(Modifier.width(320.dp).heightIn(max = 400.dp)) { content() }
        }
    }
}

/** "Add to folder": a new folder or one of the others. */
@Composable
fun FolderPicker(state: LauncherState, app: AppEntry) {
    val first = remember { FocusRequester() }
    LaunchedEffect(app.key) { focusWhenReady(first) }
    val current = state.folderOf(app.key)
    val targets = state.prefs.folders.filter { it.id != current?.id }
    Panel(app, stringResource(R.string.folder_pick_title, app.label)) {
        LazyColumn(verticalArrangement = ListSpacing, contentPadding = PaddingValues(vertical = 4.dp)) {
            item {
                FocusRow(stringResource(R.string.folder_new), focusRequester = first) {
                    state.pickFolderFor = null
                    state.createFolder(app)
                }
            }
            items(targets, key = { it.id }) { f ->
                val count = state.folderContents[f.id].orEmpty().size
                FocusRow(f.name, value = pluralStringResource(R.plurals.folder_apps, count, count)) {
                    state.pickFolderFor = null
                    state.moveToFolder(app, f.id)
                }
            }
            item { FocusRow(stringResource(R.string.action_cancel)) { state.pickFolderFor = null } }
        }
    }
}

/** Rename a folder: a few common names, or any name with the on-screen keyboard. */
@Composable
fun FolderRename(state: LauncherState, folder: Folder) {
    val context = LocalContext.current
    val first = remember { FocusRequester() }
    LaunchedEffect(folder.id) { focusWhenReady(first) }
    val tile = state.visibleApps.firstOrNull { it.folderId == folder.id }
    val suggestions = stringArrayResource(R.array.folder_names).filter { !it.equals(folder.name, ignoreCase = true) }
    Panel(tile, stringResource(R.string.folder_rename_title)) {
        LazyColumn(verticalArrangement = ListSpacing, contentPadding = PaddingValues(vertical = 4.dp)) {
            item {
                FocusRow(
                    stringResource(R.string.folder_custom_name),
                    subtitle = stringResource(R.string.folder_custom_name_sub),
                    focusRequester = first,
                ) {
                    promptFolderName(context, folder.name) { name ->
                        state.renameFolder(folder.id, name)
                        state.renameFolderId = null
                    }
                }
            }
            items(suggestions) { name ->
                FocusRow(name) {
                    state.renameFolder(folder.id, name)
                    state.renameFolderId = null
                }
            }
            item { FocusRow(stringResource(R.string.action_cancel)) { state.renameFolderId = null } }
        }
    }
}

/**
 * A plain system dialog with a text field: the Fire TV keyboard handles
 * remote input best with a classic EditText.
 */
private fun promptFolderName(context: android.content.Context, current: String, onDone: (String) -> Unit) {
    val input = EditText(context).apply {
        setText(current)
        setSelectAllOnFocus(true)
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        imeOptions = EditorInfo.IME_ACTION_DONE
        filters = arrayOf(android.text.InputFilter.LengthFilter(Folder.MAX_NAME))
    }
    val box = FrameLayout(context).apply {
        val pad = (24 * context.resources.displayMetrics.density).toInt()
        setPadding(pad, pad / 2, pad, 0)
        addView(input)
    }
    lateinit var dialog: AlertDialog
    fun finish() {
        val name = Folder.cleanName(input.text.toString())
        if (name.isNotEmpty()) onDone(name)
        dialog.dismiss()
    }
    dialog = AlertDialog.Builder(context, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        .setTitle(R.string.folder_rename_title)
        .setView(box)
        .setPositiveButton(android.R.string.ok) { _, _ -> finish() }
        .setNegativeButton(R.string.action_cancel, null)
        .create()
    input.setOnEditorActionListener { _, action, _ ->
        if (action == EditorInfo.IME_ACTION_DONE) { finish(); true } else false
    }
    dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
    dialog.show()
    input.requestFocus()
}
