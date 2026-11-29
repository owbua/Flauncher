// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.yauncher.home

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import io.github.owbua.yauncher.data.Prefs

/**
 * Makes the remote's Home button open Yauncher instead of Amazon's home screen.
 *
 * Fire OS swallows KEYCODE_HOME before any app sees it and does not let
 * sideloaded apps become the default home activity. What we *can* observe is
 * the side effect: Amazon's home activity coming to the foreground. When that
 * happens we immediately bring Yauncher back on top. Amazon home is visible
 * for a split second, which is the price of not needing root.
 *
 * The approach is the one pioneered by "Home on Fire"
 * (https://github.com/toolicious/home-on-fire, GPL-3.0). Because the redirect
 * target is always Yauncher itself, this is a much smaller variant of it.
 *
 * Additional triggers:
 *  - Back on Amazon home → Yauncher (Back reaches accessibility services).
 *  - Screen on (wake from standby) while Amazon home is in front → Yauncher.
 *  - Service connected while Amazon home is in front (e.g. right after boot).
 *
 * Escape hatch: Yauncher's settings can open Amazon home on purpose
 * ([beginAmazonSession]); the redirect then pauses until the user leaves
 * Amazon home for another app.
 */
class HomeRedirectService : AccessibilityService() {

    private val main = Handler(Looper.getMainLooper())
    private lateinit var prefs: SharedPreferences
    private var screenOnReceiver: BroadcastReceiver? = null

    private var currentPkg: String? = null
    private var currentCls: String? = null
    private var previousPkg: String? = null

    private var lastLaunchAt = 0L
    private var lastAppsGridAt = 0L
    private var backDownConsumed = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        prefs = Prefs.raw(this)
        amazonSession = false
        registerScreenOn()
        Log.i(TAG, "Home redirect service connected")
        // Seed tracking; if Amazon home is already showing (boot), take over.
        main.postDelayed({
            val live = liveForegroundPackage()
            if (live != null && currentPkg == null) currentPkg = live
            if (live == AMAZON_LAUNCHER && redirectEnabled() && prefs.getBoolean(Prefs.KEY_LAUNCH_ON_WAKE, true)) {
                launchYauncher("service connected on Amazon home", reset = true)
            }
        }, 400)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        val cls = event.className?.toString()
        val now = SystemClock.uptimeMillis()

        // Track the foreground at activity granularity. Framework decor windows
        // (android.widget.FrameLayout & co.) fire during hand-offs and overlays
        // and must not move the tracker.
        val realContent = cls != null && !cls.startsWith("android.")
        if (realContent && (pkg != currentPkg || cls != currentCls)) {
            previousPkg = currentPkg
            currentPkg = pkg
            currentCls = cls
        }

        if (pkg == AMAZON_APPS_GRID) {
            // The remote's Apps button opens Amazon's app library via the
            // Appstore, which then hands over to the Amazon launcher. That is
            // not a Home press, so leave the user there.
            lastAppsGridAt = now
            return
        }

        // Leaving Amazon home for a real app ends a deliberate Amazon visit.
        if (amazonSession && realContent && pkg != AMAZON_LAUNCHER && pkg != KIDS_LAUNCHER &&
            isLeanbackLaunchable(pkg)
        ) {
            amazonSession = false
        }

        if (!isAmazonHome(pkg, cls)) return
        if (!redirectEnabled()) return
        if (amazonSession) return
        if (now - lastAppsGridAt < APPS_HANDOVER_MS) return
        // One Home press can produce several window events.
        if (now - lastLaunchAt < DUPLICATE_GUARD_MS) return

        // Home pressed while Yauncher itself was in front → jump to the top row.
        val reset = previousPkg == packageName
        launchYauncher("Home redirect (from $previousPkg)", reset)
    }

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event == null || event.keyCode != KeyEvent.KEYCODE_BACK) return false
        if (!redirectEnabled() || !prefs.getBoolean(Prefs.KEY_BACK_ON_AMAZON, true)) return false

        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount == 0) {
                    backDownConsumed = isAmazonHomeInFront()
                }
                return backDownConsumed
            }
            KeyEvent.ACTION_UP -> {
                if (!backDownConsumed) return false
                backDownConsumed = false
                amazonSession = false
                launchYauncher("Back on Amazon home", reset = false)
                return true
            }
        }
        return false
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        if (instance === this) instance = null
        screenOnReceiver?.let { runCatching { unregisterReceiver(it) } }
        screenOnReceiver = null
        main.removeCallbacksAndMessages(null)
    }

    // ------------------------------------------------------------------------

    private fun redirectEnabled() = prefs.getBoolean(Prefs.KEY_REDIRECT_HOME, true)

    private fun launchYauncher(reason: String, reset: Boolean) {
        lastLaunchAt = SystemClock.uptimeMillis()
        if (HomeLauncher.launchSelf(this, reset)) Log.i(TAG, "$reason → Yauncher")
    }

    /**
     * ACTION_SCREEN_ON can only be registered at runtime. Fire OS usually wakes
     * into Amazon home instead of the last app, so take over if that happens.
     */
    private fun registerScreenOn() {
        if (screenOnReceiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                main.postDelayed({
                    if (!redirectEnabled() || amazonSession) return@postDelayed
                    if (!prefs.getBoolean(Prefs.KEY_LAUNCH_ON_WAKE, true)) return@postDelayed
                    if (liveForegroundPackage() == AMAZON_LAUNCHER) {
                        launchYauncher("Wake from standby", reset = true)
                    }
                }, WAKE_DELAY_MS)
            }
        }
        registerReceiver(r, IntentFilter(Intent.ACTION_SCREEN_ON))
        screenOnReceiver = r
    }

    private fun isAmazonHomeInFront(): Boolean {
        if (!isAmazonHome(currentPkg, currentCls)) return false
        // The tracker can be stale (sub-windows, dialogs); confirm live.
        val live = liveForegroundPackage()
        return live == null || live == AMAZON_LAUNCHER || live == KIDS_LAUNCHER
    }

    @Suppress("DEPRECATION")
    private fun liveForegroundPackage(): String? {
        val root = rootInActiveWindow ?: return null
        return try {
            root.packageName?.toString()
        } finally {
            runCatching { root.recycle() }
        }
    }

    private fun isLeanbackLaunchable(pkg: String): Boolean = try {
        packageManager.getLeanbackLaunchIntentForPackage(pkg) != null ||
            packageManager.getLaunchIntentForPackage(pkg) != null
    } catch (_: Exception) {
        false
    }

    companion object {
        private const val TAG = HomeLauncher.TAG

        const val AMAZON_LAUNCHER = HomeLauncher.AMAZON_LAUNCHER
        private const val AMAZON_HOME_ACTIVITY = "com.amazon.tv.launcher.ui.HomeActivity_vNext"
        private const val KIDS_LAUNCHER = "com.amazon.tahoe"
        private const val KIDS_HOME_ACTIVITY = "com.amazon.tahoe.ftv.HomeActivity"
        private const val AMAZON_APPS_GRID = "com.amazon.venezia"

        private const val APPS_HANDOVER_MS = 2_000L
        private const val DUPLICATE_GUARD_MS = 400L
        private const val WAKE_DELAY_MS = 600L

        @Volatile private var instance: HomeRedirectService? = null
        @Volatile private var amazonSession = false

        val isRunning: Boolean get() = instance != null

        fun beginAmazonSession() { amazonSession = true }
        fun endAmazonSession() { amazonSession = false }

        fun isAmazonHome(pkg: String?, cls: String?): Boolean =
            (pkg == AMAZON_LAUNCHER && cls == AMAZON_HOME_ACTIVITY) ||
                (pkg == KIDS_LAUNCHER && cls == KIDS_HOME_ACTIVITY)
    }
}
