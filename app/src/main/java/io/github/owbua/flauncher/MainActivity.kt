// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.remember
import android.view.accessibility.AccessibilityManager
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.lifecycleScope
import io.github.owbua.flauncher.home.AccessibilityHelper
import io.github.owbua.flauncher.home.ButtonLearning
import io.github.owbua.flauncher.home.RedirectPrefs
import io.github.owbua.flauncher.home.HomeLauncher
import io.github.owbua.flauncher.ui.AppMenu
import io.github.owbua.flauncher.ui.FolderPicker
import io.github.owbua.flauncher.ui.FolderRename
import io.github.owbua.flauncher.ui.FolderScreen
import androidx.compose.runtime.key
import io.github.owbua.flauncher.ui.HomeScreen
import io.github.owbua.flauncher.ui.SettingsScreen
import io.github.owbua.flauncher.ui.LocalReduceMotion
import io.github.owbua.flauncher.ui.FlauncherTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var state: LauncherState
    private var reloadJob: Job? = null

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = scheduleReload()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        state = LauncherState(this)
        setContent {
            FlauncherTheme {
                CompositionLocalProvider(LocalReduceMotion provides state.prefs.reduceMotion) { Root(state) }
            }
        }

        registerReceiver(packageReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        })
        reloadJob = lifecycleScope.launch { state.reload() }
        if (intent?.getBooleanExtra(HomeLauncher.EXTRA_OPEN_SETTINGS, false) == true) state.settingsOpen = true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(HomeLauncher.EXTRA_RESET, false)) state.requestReset()
        if (intent.getBooleanExtra(HomeLauncher.EXTRA_OPEN_SETTINGS, false)) {
            state.menuFor = null
            state.movingKey = null
            state.closeOverlays()
            state.settingsOpen = true
        }
    }

    override fun onResume() {
        super.onResume()
        state.onResume()
        // Fire OS tends to switch accessibility services off after an app
        // update. If we may write secure settings, quietly turn ours back on.
        if (RedirectPrefs(this).isHijackEnabled && !AccessibilityHelper.isOurServiceEnabled(this)) {
            AccessibilityHelper.enableOurService(this)
        }
        // A remote button was learned while another app was in front.
        ButtonLearning.processPending(this)
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(packageReceiver) }
        super.onDestroy()
    }

    private fun scheduleReload() {
        reloadJob?.cancel()
        reloadJob = lifecycleScope.launch {
            delay(400) // installs fire several broadcasts in a row
            state.reload()
        }
    }
}

@Composable
private fun Root(state: LauncherState) {
    // The launcher must never "finish": Back on the home screen only scrolls
    // back to the first row. Otherwise Amazon home would show up.
    BackHandler {
        when {
            state.menuFor != null -> state.menuFor = null
            state.renameFolderId != null -> state.renameFolderId = null
            state.pickFolderFor != null -> state.pickFolderFor = null
            state.movingKey != null -> state.movingKey = null
            state.settingsOpen -> state.settingsOpen = false
            state.openFolderId != null -> state.openFolderId = null
            else -> state.requestReset()
        }
    }
    // The Home redirect is an accessibility service, so Compose would build and
    // diff accessibility data for every focus move – real work on a Fire TV
    // stick. Unless a screen reader is running, Flauncher opts out of that.
    val context = LocalContext.current
    val screenReader = remember {
        (context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager).isTouchExplorationEnabled
    }
    Box(Modifier.fillMaxSize().then(if (screenReader) Modifier else Modifier.clearAndSetSemantics { })) {
        // Settings cover the whole screen: stop drawing the home screen below them.
        val homeHidden = state.settingsOpen
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = if (homeHidden) 0f else 1f }) { HomeScreen(state) }
        state.openFolderId?.let { id -> key(id) { FolderScreen(state, id, hidden = homeHidden) } }
        if (state.settingsOpen) SettingsScreen(state)
        state.pickFolderFor?.let { FolderPicker(state, it) }
        state.folder(state.renameFolderId)?.let { FolderRename(state, it) }
        val menuApp = state.menuFor
        AnimatedVisibility(
            visible = menuApp != null,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(100)),
        ) {
            // Keep showing the last app while fading out.
            val app = menuApp ?: state.lastMenuApp
            if (app != null) AppMenu(state, app)
        }
    }
}
