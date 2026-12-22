// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher.home

import android.app.Notification
import android.content.Context
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/**
 * Knows whether Obtainium has found app updates, so Flauncher can show a badge.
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
    private const val FILE = "obtainium_updates"
    private const val KEY_COUNT = "count"
    private const val KEY_MESSAGE = "message"
    private const val KEY_POSTED = "posted"

    const val PACKAGE = "dev.imranr.obtainium"
    private const val CHANNEL_UPDATES = "UPDATES_AVAILABLE"
    private const val CHANNEL_INSTALLED = "APPS_UPDATED"

    /** Number of apps with an update, as last reported by Obtainium (0 = none). */
    var count by mutableIntStateOf(0)
        private set

    /**
     * Obtainium's notification text. It always starts with the name of the first
     * app that has an update ("Kodi has an update.", "Kodi und 2 weitere Apps …"),
     * which is how the top shelf can tell that this one app has an update.
     */
    var message by mutableStateOf("")
        private set
    /** When that notification arrived. */
    private var postedAt = 0L

    private var loaded = false

    @JvmStatic
    fun isObtainium(pkg: String?) = pkg != null && pkg.startsWith(PACKAGE)

    /** Reads the persisted state once (the service may have recorded it earlier). */
    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val sp = prefs(ctx)
        count = sp.getInt(KEY_COUNT, 0)
        message = sp.getString(KEY_MESSAGE, "").orEmpty()
        postedAt = sp.getLong(KEY_POSTED, 0L)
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
                set(ctx, countFromMessage(text), text)
            }
            CHANNEL_INSTALLED -> set(ctx, 0, "")
        }
    }

    /** Obtainium came to the front: it shows the updates itself now. */
    @JvmStatic
    fun onObtainiumOpened(ctx: Context) {
        load(ctx)
        if (count != 0) set(ctx, 0, "")
    }

    /**
     * True if Obtainium named the app [label] as having an update and the app has
     * not been updated since ([lastUpdateTime] from the package manager).
     */
    fun mentions(label: String, lastUpdateTime: Long): Boolean =
        count > 0 && lastUpdateTime < postedAt && namesApp(message, label)

    private fun set(ctx: Context, value: Int, text: String) {
        count = value
        message = if (value > 0) text else ""
        postedAt = System.currentTimeMillis()
        prefs(ctx).edit {
            putInt(KEY_COUNT, value)
            putString(KEY_MESSAGE, message)
            putLong(KEY_POSTED, postedAt)
        }
    }

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /**
     * "Kodi has an update." -> 1, "Kodi and 3 more apps have updates." -> 4 (in any
     * language: the last free-standing number is the "N more"). Empty -> 0.
     */
    /**
     * Does [message] name the app [label] first? Compared on letters and digits only.
     * Where the English or German wording is recognised, the name is cut out and
     * either may be the start of the other ("jellyfin-androidtv" vs. "Jellyfin",
     * "Kodi" vs. "Kodi Media Center"); otherwise the message has to start with the label.
     */
    internal fun namesApp(message: String, label: String): Boolean {
        val l = normalize(label)
        if (l.length < 3) return false
        val name = NAME_END.find(message)?.let { normalize(message.substring(0, it.range.first)) }
        return if (name != null && name.length >= 3) name.startsWith(l) || l.startsWith(name)
        else normalize(message).startsWith(l)
    }

    /** Where the app name ends in Obtainium's en/de update texts. */
    private val NAME_END = Regex("""\s+(has an update|hat eine Aktualisierung|and \d+ more|und \d+ weitere)""")

    private fun normalize(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    internal fun countFromMessage(text: String): Int {
        if (text.isBlank()) return 0
        val more = Regex("""(?<![\p{L}\d.])\d+(?![\p{L}\d.])""").findAll(text).lastOrNull()?.value?.toIntOrNull()
        return if (more != null && more in 1..999) more + 1 else 1
    }
}
