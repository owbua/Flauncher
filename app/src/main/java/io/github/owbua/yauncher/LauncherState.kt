// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.yauncher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Rect
import io.github.owbua.yauncher.data.AppEntry
import io.github.owbua.yauncher.data.AppRepository
import io.github.owbua.yauncher.data.InternalTile
import io.github.owbua.yauncher.data.Prefs
import io.github.owbua.yauncher.data.arrange
import io.github.owbua.yauncher.home.HomeLauncher
import io.github.owbua.yauncher.home.SystemScreens
import io.github.owbua.yauncher.home.ObtainiumUpdates
import io.github.owbua.yauncher.home.HomeRedirectService

enum class Direction { LEFT, RIGHT, UP, DOWN }

const val VPN_APP = "com.tailscale.ipn"
private const val SETTINGS_ARRIVAL_WINDOW_MS = 4_000L

/** UI state + actions of the launcher. Owned by [MainActivity]. */
class LauncherState(private val activity: Activity) {

    val prefs = Prefs(activity)
    private val repo = AppRepository(activity)

    var allApps by mutableStateOf<List<AppEntry>>(emptyList())
        private set
    var loaded by mutableStateOf(false)
        private set

    val visibleApps by derivedStateOf { arrange(allApps, prefs.order, prefs.hidden) }
    val hiddenApps by derivedStateOf {
        allApps.filter { it.key in prefs.hidden }.sortedBy { it.label.lowercase() }
    }

    /** App whose options sheet is open. */
    private var _menuFor by mutableStateOf<AppEntry?>(null)
    var menuFor: AppEntry?
        get() = _menuFor
        set(value) {
            if (value != null) {
                lastMenuApp = value
                if (!prefs.shelfHintDone) prefs.shelfHintDone = true
            }
            _menuFor = value
        }
    /** Last app the options sheet was shown for (used for the fade-out). */
    var lastMenuApp: AppEntry? = null
        private set
    /** Key of the app currently being moved ("wiggle mode"). */
    var movingKey by mutableStateOf<String?>(null)
    var settingsOpen by mutableStateOf(false)

    /** Incremented to make the home screen jump back to the first app. */
    var resetSignal by mutableIntStateOf(0)
        private set
    /** Incremented on every resume so status texts refresh. */
    var resumeTick by mutableIntStateOf(0)
        private set

    suspend fun reload() {
        allApps = repo.loadApps(allApps)
        loaded = true
    }

    fun onResume() { resumeTick++ }

    /** For screenshot tests / previews: show a fixed set of apps. */
    @androidx.annotation.VisibleForTesting
    fun replaceApps(apps: List<AppEntry>) {
        allApps = apps
        loaded = true
    }

    fun requestReset() {
        menuFor = null
        movingKey = null
        settingsOpen = false
        resetSignal++
    }

    // --- launching -------------------------------------------------------

    fun open(app: AppEntry, sourceBounds: Rect?) {
        when (app.internal) {
            InternalTile.YAUNCHER_SETTINGS -> { settingsOpen = true; return }
            InternalTile.SYSTEM_SETTINGS -> {
                openSystemSettings()
                return
            }
            null -> Unit
        }
        val intent = repo.launchIntent(app) ?: return
        if (start(intent, sourceBounds)) prefs.markLaunched(app.key)
    }

    private fun start(intent: Intent, bounds: Rect?): Boolean = try {
        val opts = bounds?.let {
            ActivityOptions.makeScaleUpAnimation(
                activity.window.decorView,
                it.left.toInt(), it.top.toInt(), it.width.toInt(), it.height.toInt(),
            ).toBundle()
        }
        activity.startActivity(intent, opts)
        true
    } catch (e: Exception) {
        Log.w(HomeLauncher.TAG, "Cannot start $intent", e)
        Toast.makeText(activity, R.string.cannot_open, Toast.LENGTH_SHORT).show()
        false
    }

    fun openAppInfo(app: AppEntry) {
        val pkg = app.packageName ?: return
        start(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            null,
        )
    }

    fun uninstall(app: AppEntry) {
        val pkg = app.packageName ?: return
        @Suppress("DEPRECATION")
        start(Intent(Intent.ACTION_UNINSTALL_PACKAGE, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), null)
    }

    /** The top-level Fire TV settings menu, see [SystemScreens.rootSettingsIntent]. */
    fun openSystemSettings() {
        val (intent, viaAmazonLauncher) = SystemScreens.rootSettingsIntent(activity) ?: run {
            Toast.makeText(activity, R.string.cannot_open, Toast.LENGTH_SHORT).show()
            return
        }
        // The menu lives inside Amazon's launcher: keep the Home redirect from
        // replacing it with Yauncher right away – for this one arrival only, so ⌂ Home
        // pressed in the menu still leads back to Yauncher.
        if (viaAmazonLauncher) HomeRedirectService.allowNextAmazonHome(SETTINGS_ARRIVAL_WINDOW_MS)
        if (!start(intent, null) && viaAmazonLauncher) HomeRedirectService.allowNextAmazonHome(0)
    }

    fun openWifiSettings() {
        val i = SystemScreens.wifiIntent(activity)
        if (i == null) Toast.makeText(activity, R.string.cannot_open, Toast.LENGTH_SHORT).show() else start(i, null)
    }

    /** The VPN app (Tailscale by default). */
    fun openVpnApp() {
        val pkg = VPN_APP
        val pm = activity.packageManager
        val i = (pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg))
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (i == null) {
            Toast.makeText(activity, activity.getString(R.string.app_not_installed, "Tailscale"), Toast.LENGTH_SHORT).show()
        } else if (start(i, null)) {
            prefs.markLaunched(pkg)
        }
    }

    /** Obtainium (Play-less app updater), regular or F-Droid build. */
    fun openObtainium() {
        val pm = activity.packageManager
        val intent = listOf(ObtainiumUpdates.PACKAGE, ObtainiumUpdates.PACKAGE + ".fdroid").firstNotNullOfOrNull { pkg ->
            pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
        }?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent == null) {
            Toast.makeText(activity, activity.getString(R.string.app_not_installed, "Obtainium"), Toast.LENGTH_SHORT).show()
            return
        }
        if (start(intent, null)) ObtainiumUpdates.onObtainiumOpened(activity)
    }

    fun openAmazonHome() {
        if (!HomeLauncher.openAmazonHome(activity)) {
            Toast.makeText(activity, R.string.cannot_open, Toast.LENGTH_SHORT).show()
        }
    }

    // --- arranging -------------------------------------------------------

    fun move(key: String, dir: Direction) {
        val list = visibleApps.map { it.key }.toMutableList()
        val from = list.indexOf(key)
        if (from < 0) return
        val cols = prefs.columns
        val to = when (dir) {
            Direction.LEFT -> from - 1
            Direction.RIGHT -> from + 1
            Direction.UP -> from - cols
            Direction.DOWN -> from + cols
        }.coerceIn(0, list.lastIndex)
        if (to == from) return
        list.removeAt(from)
        list.add(to, key)
        saveOrder(list)
    }

    private fun saveOrder(visibleKeys: List<String>) {
        if (prefs.hidden.isEmpty()) {
            prefs.order = visibleKeys
            return
        }
        // Fill only the visible slots, leaving each hidden app at its original index.
        val moved = visibleKeys.iterator()
        prefs.order = arrange(allApps, prefs.order, emptySet()).map {
            if (it.key in prefs.hidden) it.key else moved.next()
        }
    }

    fun hide(app: AppEntry) {
        if (app.internal == InternalTile.YAUNCHER_SETTINGS) return // never lock the user out
        // Freeze the current order first so un-hiding puts the app back in place.
        prefs.order = arrange(allApps, prefs.order, emptySet()).map { it.key }
        prefs.hidden = prefs.hidden + app.key
    }

    fun unhide(key: String) {
        prefs.hidden = prefs.hidden - key
    }

    fun resetOrder() {
        prefs.order = emptyList()
    }
}
