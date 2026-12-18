// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.yauncher.home

import android.app.Notification
import android.content.Context
import android.os.Build
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/**
 * Knows whether Obtainium has found app updates, so Yauncher can show a badge.
 *
 * Obtainium checks for updates in the background and posts a notification on
 * its "UPDATES_AVAILABLE" channel ("X has an update." / "X and N more apps have
 * updates."). The Home redirect service is an accessibility service, which
 * also receives notification events – so no extra permission or adb step is
 * needed. Accessibility only reports notifications being *posted*, not
 * dismissed, so the badge is cleared when Obtainium is opened (it then shows
 * and handles the updates itself) or when it reports installed updates.
 * If updates are still pending, Obtainium's next background check posts its
 * notification again and the badge comes back.
 */
object ObtainiumUpdates {
    private const val TAG = HomeLauncher.TAG
    private const val FILE = "obtainium_updates"
    private const val KEY_COUNT = "count"

    const val PACKAGE = "dev.imranr.obtainium"
    private const val CHANNEL_UPDATES = "UPDATES_AVAILABLE"
    private const val CHANNEL_INSTALLED = "APPS_UPDATED"

    /** Number of apps with an update, as last reported by Obtainium (0 = none). */
    var count by mutableIntStateOf(0)
        private set

    private var loaded = false

    @JvmStatic
    fun isObtainium(pkg: String?) = pkg != null && pkg.startsWith(PACKAGE)

    /** Reads the persisted state once (the service may have recorded it earlier). */
    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        count = prefs(ctx).getInt(KEY_COUNT, 0)
    }

    /** Called by the accessibility service for TYPE_NOTIFICATION_STATE_CHANGED. */
    @JvmStatic
    fun onNotificationEvent(ctx: Context, event: AccessibilityEvent) {
        if (!isObtainium(event.packageName?.toString())) return
        val n = event.parcelableData as? Notification ?: return
        val channel = if (Build.VERSION.SDK_INT >= 26) n.channelId else null
        load(ctx)
        when (channel) {
            CHANNEL_UPDATES -> {
                val text = n.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
                set(ctx, countFromMessage(text))
                Log.i(TAG, "Obtainium reports updates: \"$text\" -> $count")
            }
            CHANNEL_INSTALLED -> set(ctx, 0)
        }
    }

    /** Obtainium came to the front: it shows the updates itself now. */
    @JvmStatic
    fun onObtainiumOpened(ctx: Context) {
        load(ctx)
        if (count != 0) set(ctx, 0)
    }

    private fun set(ctx: Context, value: Int) {
        count = value
        prefs(ctx).edit { putInt(KEY_COUNT, value) }
    }

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /**
     * "Kodi has an update." -> 1, "Kodi and 3 more apps have updates." -> 4 (in any
     * language: the last free-standing number is the "N more"). Empty -> 0.
     */
    internal fun countFromMessage(text: String): Int {
        if (text.isBlank()) return 0
        val more = Regex("""(?<![\p{L}\d.])\d+(?![\p{L}\d.])""").findAll(text).lastOrNull()?.value?.toIntOrNull()
        return if (more != null && more in 1..999) more + 1 else 1
    }
}
