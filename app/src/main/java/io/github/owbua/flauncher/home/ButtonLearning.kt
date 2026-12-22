// SPDX-License-Identifier: GPL-3.0-or-later
// Learn flow modelled on Home on Fire's MainActivity (GPL-3.0, toolicious).
package io.github.owbua.flauncher.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.Context
import android.view.KeyEvent
import android.widget.Toast
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import io.github.owbua.flauncher.R

/** One bindable button slot. */
sealed class Slot {
    /** Opens Flauncher. */
    data object Launcher : Slot()
    /** Goes to the Amazon home screen. */
    data object Amazon : Slot()
    /** Opens an app of the user's choice. */
    data class Custom(val index: Int) : Slot()
}

/**
 * Binds remote buttons to actions. A button either sends a key code (colour,
 * number, media keys …) or – for branded buttons like YouTube, Netflix,
 * Prime Video, ⊞ Apps – opens an app. For the latter we can only learn which
 * app window it opens and redirect whenever that window appears.
 */
object ButtonLearning {

    private const val AMAZON_HOME_PKG = "com.amazon.tv.launcher"
    private const val AMAZON_KIDS_HOME_PKG = "com.amazon.tahoe"
    private const val APPS_GRID_PKG = RedirectPrefs.APPS_WINDOW
    private const val LIVETV_PKG = "com.amazon.tv.livetv"
    private val IGNORE = setOf(
        AMAZON_HOME_PKG, AMAZON_KIDS_HOME_PKG,
        "com.amazon.tv.quicksettings.ui", "com.amazon.tv.settings.v2",
    )

    /** Slot that currently waits for a button press. */
    var learning by mutableStateOf<Slot?>(null)
        private set

    /** A branded button of a real content app was learned: ask before binding it. */
    var pendingWarning by mutableStateOf<Pair<Slot, String>?>(null)
        private set

    /** Bumped whenever a binding changes so the UI re-reads them. */
    var version by mutableIntStateOf(0)
        private set

    @Volatile private var pendingWindow: Pair<Slot, String>? = null
    @Volatile private var pendingHomeShellMsg = false

    /** Asked by the service while it keeps the settings screen in front. */
    @JvmStatic
    fun hasPending(): Boolean = pendingWindow != null || pendingHomeShellMsg

    fun start(ctx: Context, slot: Slot): Boolean {
        if (!HomeRedirectService.isRunning()) {
            Toast.makeText(ctx, R.string.learn_needs_service, Toast.LENGTH_LONG).show()
            return false
        }
        val app = ctx.applicationContext
        learning = slot
        HomeRedirectService.startLearning { keyCode -> onKeyLearned(app, slot, keyCode) }
        HomeRedirectService.startWindowLearning { pkg, cls -> onWindowLearned(app, slot, pkg, cls) }
        return true
    }

    fun cancel() {
        if (learning == null) return
        learning = null
        HomeRedirectService.stopLearning()
        HomeRedirectService.stopWindowLearning()
    }

    private fun onKeyLearned(ctx: Context, slot: Slot, keyCode: Int) {
        HomeRedirectService.stopWindowLearning()
        learning = null
        val owner = inUseBy(ctx, keyCode, RedirectPrefs.NO_WINDOW, slot)
        if (owner != null) {
            Toast.makeText(ctx, ctx.getString(R.string.map_button_in_use, owner), Toast.LENGTH_LONG).show()
            return
        }
        setBinding(ctx, slot, keyCode, RedirectPrefs.NO_WINDOW)
    }

    private fun onWindowLearned(ctx: Context, slot: Slot, pkg: String?, cls: String?) {
        HomeRedirectService.stopLearning()
        learning = null
        if (pkg == null || pkg == ctx.packageName || pkg in IGNORE) {
            // A button that only opens Amazon home cannot be told apart from Home.
            if (pkg == AMAZON_HOME_PKG || pkg == AMAZON_KIDS_HOME_PKG) {
                pendingHomeShellMsg = true
                HomeRedirectService.bringConfigToFrontDelayed()
            }
            return
        }
        if (pkg == APPS_GRID_PKG && !HomeRedirectService.isAppsGridWindow(cls)) {
            Toast.makeText(ctx, R.string.map_button_opens_store, Toast.LENGTH_LONG).show()
            HomeRedirectService.bringConfigToFrontDelayed()
            return
        }
        pendingWindow = slot to pkg
        HomeRedirectService.bringConfigToFrontDelayed()
    }

    /** Finishes a window binding once the settings screen is back in front. */
    fun processPending(ctx: Context) {
        if (pendingHomeShellMsg) {
            pendingHomeShellMsg = false
            Toast.makeText(ctx, R.string.map_button_opens_home, Toast.LENGTH_LONG).show()
        }
        val (slot, pkg) = pendingWindow ?: return
        pendingWindow = null
        if (slot is Slot.Custom && customMaps(ctx).getOrNull(slot.index)?.app == pkg) {
            Toast.makeText(ctx, R.string.map_button_is_same_app, Toast.LENGTH_LONG).show()
            return
        }
        val owner = inUseBy(ctx, RedirectPrefs.DEFAULT_LAUNCH_KEYCODE, pkg, slot)
        if (owner != null) {
            Toast.makeText(ctx, ctx.getString(R.string.map_button_in_use, owner), Toast.LENGTH_LONG).show()
            return
        }
        val isContentApp = pkg != APPS_GRID_PKG &&
            ctx.packageManager.getLeanbackLaunchIntentForPackage(pkg) != null
        if (isContentApp) pendingWarning = slot to pkg else bindWindow(ctx, slot, pkg)
    }

    fun confirmWarning(ctx: Context) {
        val (slot, pkg) = pendingWarning ?: return
        pendingWarning = null
        bindWindow(ctx, slot, pkg)
    }

    fun dismissWarning() { pendingWarning = null }

    private fun bindWindow(ctx: Context, slot: Slot, pkg: String) {
        setBinding(ctx, slot, RedirectPrefs.DEFAULT_LAUNCH_KEYCODE, pkg)
        Toast.makeText(ctx, ctx.getString(R.string.map_button_added, windowName(ctx, pkg)), Toast.LENGTH_SHORT).show()
    }

    // --- reading / writing -------------------------------------------------

    fun customMaps(ctx: Context): List<CustomMap> = RedirectPrefs(ctx).customMaps

    fun keyOf(ctx: Context, slot: Slot): Int {
        val p = RedirectPrefs(ctx)
        return when (slot) {
            Slot.Launcher -> p.launchKeycode
            Slot.Amazon -> p.amazonKeycode
            is Slot.Custom -> p.customMaps.getOrNull(slot.index)?.keyCode ?: RedirectPrefs.DEFAULT_LAUNCH_KEYCODE
        }
    }

    fun windowOf(ctx: Context, slot: Slot): String {
        val p = RedirectPrefs(ctx)
        return when (slot) {
            Slot.Launcher -> p.launchWindow
            Slot.Amazon -> p.amazonWindow
            is Slot.Custom -> p.customMaps.getOrNull(slot.index)?.window ?: RedirectPrefs.NO_WINDOW
        }
    }

    private fun setBinding(ctx: Context, slot: Slot, keyCode: Int, window: String) {
        val p = RedirectPrefs(ctx)
        when (slot) {
            Slot.Launcher -> { p.launchKeycode = keyCode; p.launchWindow = window }
            Slot.Amazon -> { p.amazonKeycode = keyCode; p.amazonWindow = window }
            is Slot.Custom -> {
                val maps = p.customMaps.toMutableList()
                if (slot.index in maps.indices) {
                    maps[slot.index] = maps[slot.index].withKeyCode(keyCode).withWindow(window)
                    p.customMaps = maps
                }
            }
        }
        // Binding a button only makes sense with the mapping switched on.
        if (keyCode != RedirectPrefs.DEFAULT_LAUNCH_KEYCODE || window.isNotEmpty()) p.isLaunchKeyEnabled = true
        version++
    }

    fun clear(ctx: Context, slot: Slot) {
        setBinding(ctx, slot, RedirectPrefs.DEFAULT_LAUNCH_KEYCODE, RedirectPrefs.NO_WINDOW)
    }

    /** Adds a mapping for [app] and returns its slot (button still to be learned). */
    fun addCustom(ctx: Context, app: String): Slot.Custom? {
        val p = RedirectPrefs(ctx)
        val maps = p.customMaps.filter { it.app.isNotEmpty() }.toMutableList()
        if (maps.size >= RedirectPrefs.MAX_CUSTOM_MAPS) return null
        maps += CustomMap(app, RedirectPrefs.DEFAULT_LAUNCH_KEYCODE, RedirectPrefs.NO_WINDOW)
        p.customMaps = maps
        version++
        return Slot.Custom(maps.lastIndex)
    }

    fun changeCustomApp(ctx: Context, index: Int, app: String) {
        val p = RedirectPrefs(ctx)
        val maps = p.customMaps.toMutableList()
        if (index !in maps.indices) return
        // A button that opens this very app cannot redirect to it.
        val m = maps[index]
        maps[index] = if (m.window == app) CustomMap(app, m.keyCode, RedirectPrefs.NO_WINDOW) else m.withApp(app)
        p.customMaps = maps
        version++
    }

    fun removeCustom(ctx: Context, index: Int) {
        val p = RedirectPrefs(ctx)
        val maps = p.customMaps.toMutableList()
        if (index !in maps.indices) return
        maps.removeAt(index)
        p.customMaps = maps
        version++
    }

    private fun inUseBy(ctx: Context, keyCode: Int, window: String, slot: Slot): String? {
        fun same(kA: Int, wA: String, kB: Int, wB: String) =
            (kA != RedirectPrefs.DEFAULT_LAUNCH_KEYCODE && kA == kB) || (wA.isNotEmpty() && wA == wB)
        val p = RedirectPrefs(ctx)
        if (slot != Slot.Launcher && same(keyCode, window, p.launchKeycode, p.launchWindow)) {
            return ctx.getString(R.string.slot_launcher)
        }
        if (slot != Slot.Amazon && same(keyCode, window, p.amazonKeycode, p.amazonWindow)) {
            return ctx.getString(R.string.slot_amazon)
        }
        p.customMaps.forEachIndexed { i, m ->
            if (slot == Slot.Custom(i) || m.app.isEmpty()) return@forEachIndexed
            if (same(keyCode, window, m.keyCode, m.window)) return appLabel(ctx, m.app)
        }
        return null
    }

    // --- naming --------------------------------------------------------------

    fun describe(ctx: Context, slot: Slot): String {
        if (learning == slot) return ctx.getString(R.string.learn_press_now)
        val key = keyOf(ctx, slot)
        val win = windowOf(ctx, slot)
        return when {
            key != RedirectPrefs.DEFAULT_LAUNCH_KEYCODE -> keyName(ctx, key)
            win.isNotEmpty() -> ctx.getString(R.string.button_of_app, windowName(ctx, win))
            else -> ctx.getString(R.string.button_none)
        }
    }

    fun windowName(ctx: Context, win: String): String {
        val pkg = win.substringBefore('/')
        return when (pkg) {
            APPS_GRID_PKG -> "⊞ Apps"
            LIVETV_PKG -> "Live TV"
            else -> appLabel(ctx, pkg)
        }
    }

    fun appLabel(ctx: Context, pkg: String): String = try {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) {
        pkg
    }

    fun keyName(ctx: Context, keyCode: Int): String = when (keyCode) {
        KeyEvent.KEYCODE_PROG_RED -> ctx.getString(R.string.key_red)
        KeyEvent.KEYCODE_PROG_GREEN -> ctx.getString(R.string.key_green)
        KeyEvent.KEYCODE_PROG_YELLOW -> ctx.getString(R.string.key_yellow)
        KeyEvent.KEYCODE_PROG_BLUE -> ctx.getString(R.string.key_blue)
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "⏯"
        KeyEvent.KEYCODE_MEDIA_REWIND -> "⏪"
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> "⏩"
        KeyEvent.KEYCODE_CHANNEL_UP -> "CH +"
        KeyEvent.KEYCODE_CHANNEL_DOWN -> "CH −"
        KeyEvent.KEYCODE_GUIDE -> ctx.getString(R.string.key_guide)
        KeyEvent.KEYCODE_CAPTIONS -> ctx.getString(R.string.key_captions)
        KeyEvent.KEYCODE_TV -> "TV"
        KeyEvent.KEYCODE_SETTINGS -> ctx.getString(R.string.key_settings)
        KeyEvent.KEYCODE_BOOKMARK -> ctx.getString(R.string.key_bookmark)
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> (keyCode - KeyEvent.KEYCODE_0).toString()
        else -> KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_").replace('_', ' ')
            .lowercase().replaceFirstChar { it.uppercase() }
    }
}
