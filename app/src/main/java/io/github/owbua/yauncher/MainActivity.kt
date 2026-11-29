// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.yauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.lifecycle.lifecycleScope
import io.github.owbua.yauncher.home.AccessibilityToggle
import io.github.owbua.yauncher.home.HomeLauncher
import io.github.owbua.yauncher.ui.AppMenu
import io.github.owbua.yauncher.ui.HomeScreen
import io.github.owbua.yauncher.ui.SettingsScreen
import io.github.owbua.yauncher.ui.YauncherTheme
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
        setContent { YauncherTheme { Root(state) } }

        registerReceiver(packageReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        })
        lifecycleScope.launch { state.reload() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(HomeLauncher.EXTRA_RESET, false)) state.requestReset()
    }

    override fun onResume() {
        super.onResume()
        state.onResume()
        // Fire OS tends to switch accessibility services off after an app
        // update. If we may write secure settings, quietly turn ours back on.
        if (state.prefs.redirectHome && !AccessibilityToggle.isEnabled(this)) {
            AccessibilityToggle.setEnabled(this, true)
        }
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
            state.movingKey != null -> state.movingKey = null
            state.settingsOpen -> state.settingsOpen = false
            else -> state.requestReset()
        }
    }
    Box(Modifier.fillMaxSize()) {
        val homeAlpha by animateFloatAsState(if (state.settingsOpen) 0f else 1f, tween(220), label = "home")
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = homeAlpha }) { HomeScreen(state) }
        AnimatedVisibility(
            visible = state.settingsOpen,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180)),
        ) { SettingsScreen(state) }
        val menuApp = state.menuFor
        AnimatedVisibility(
            visible = menuApp != null,
            enter = fadeIn(tween(160)) + scaleIn(tween(200), initialScale = 0.96f),
            exit = fadeOut(tween(120)),
        ) {
            // Keep showing the last app while fading out.
            val app = menuApp ?: state.lastMenuApp
            if (app != null) AppMenu(state, app)
        }
    }
}
