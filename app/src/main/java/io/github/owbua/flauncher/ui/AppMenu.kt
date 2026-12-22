// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.owbua.flauncher.LauncherState
import io.github.owbua.flauncher.R
import io.github.owbua.flauncher.data.AppEntry
import io.github.owbua.flauncher.data.InternalTile

/** Options for one app – shown on long-press OK or ☰. */
@Composable
fun AppMenu(state: LauncherState, app: AppEntry) {
    val first = remember { FocusRequester() }
    LaunchedEffect(app.key) { focusWhenReady(first) }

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
                AppArtwork(app, Modifier.size(320.dp, 180.dp))
                Spacer(Modifier.height(18.dp))
                Text(
                    app.label,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Tones.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(320.dp),
                )
            }
            Spacer(Modifier.width(36.dp))
            Column(Modifier.width(280.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FocusRow(stringResource(R.string.action_open), focusRequester = first) {
                    state.menuFor = null
                    state.open(app, null)
                }
                FocusRow(stringResource(R.string.action_move)) {
                    state.menuFor = null
                    state.movingKey = app.key
                }
                val folderId = app.folderId
                if (folderId != null) {
                    FocusRow(stringResource(R.string.action_rename)) {
                        state.menuFor = null
                        state.renameFolderId = folderId
                    }
                    FocusRow(stringResource(R.string.action_dissolve_folder)) {
                        state.menuFor = null
                        state.dissolveFolder(folderId)
                    }
                } else if (state.folderOf(app.key) != null) {
                    FocusRow(stringResource(R.string.action_remove_from_folder)) {
                        state.menuFor = null
                        state.removeFromFolder(app)
                    }
                    FocusRow(stringResource(R.string.action_other_folder)) {
                        state.menuFor = null
                        state.pickFolderFor = app
                    }
                } else {
                    FocusRow(stringResource(R.string.action_add_to_folder)) {
                        state.menuFor = null
                        state.pickFolderFor = app
                    }
                }
                if (app.internal != InternalTile.FLAUNCHER_SETTINGS && folderId == null) {
                    FocusRow(stringResource(R.string.action_hide)) {
                        state.menuFor = null
                        state.hide(app)
                    }
                }
                if (app.packageName != null) {
                    FocusRow(stringResource(R.string.action_app_info)) {
                        state.menuFor = null
                        state.openAppInfo(app)
                    }
                    if (!app.isSystemApp) {
                        FocusRow(stringResource(R.string.action_uninstall), destructive = true) {
                            state.menuFor = null
                            state.uninstall(app)
                        }
                    }
                }
                FocusRow(stringResource(R.string.action_cancel)) { state.menuFor = null }
            }
        }
    }
}
