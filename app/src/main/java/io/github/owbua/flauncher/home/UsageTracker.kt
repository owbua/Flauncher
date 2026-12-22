// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher.home

import android.content.Context
import androidx.core.content.edit
import java.util.Calendar
import java.util.TimeZone

/**
 * Measures how long each app is in front, for the top shelf ("Today · 1 h 40 min").
 *
 * The Home redirect service already follows every foreground window change, so it
 * reports them here: the app that comes to the front starts a session, the next
 * foreground change or the screen going off ends it. Only finished sessions are
 * stored, per app and per day, for the last [KEEP_DAYS] days. A session that is
 * still open when the process dies is simply lost, so nothing is ever counted
 * twice or across standby. No usage-stats permission is needed.
 */
object UsageTracker {
    private const val FILE = "usage"
    const val KEEP_DAYS = 14
    const val DAY_MS = 86_400_000L

    private var currentPkg: String? = null
    private var since = 0L

    /** [pkg] is now in front (null: nothing worth counting, e.g. our own launcher). */
    @JvmStatic
    @JvmOverloads
    fun onForeground(ctx: Context, pkg: String?, now: Long = System.currentTimeMillis()) {
        if (pkg == currentPkg) return
        finish(ctx, now)
        if (pkg != null && pkg != ctx.packageName) {
            currentPkg = pkg
            since = now
        }
    }

    /** Screen off / standby: stop counting until the next foreground change. */
    @JvmStatic
    @JvmOverloads
    fun onScreenOff(ctx: Context, now: Long = System.currentTimeMillis()) = finish(ctx, now)

    private fun finish(ctx: Context, now: Long) {
        val pkg = currentPkg ?: return
        currentPkg = null
        if (now <= since) return
        val sp = prefs(ctx)
        val zone = TimeZone.getDefault()
        val updated = add(decode(sp.getString(pkg, null)), since, now, zone)
        val keepFrom = today(now, zone) - (KEEP_DAYS - 1)
        sp.edit { putString(pkg, encode(updated.filterKeys { it >= keepFrom })) }
    }

    /** Milliseconds in front per epoch day (local time) for [pkg], including the running session. */
    fun daily(ctx: Context, pkg: String, now: Long = System.currentTimeMillis()): Map<Long, Long> {
        val stored = decode(prefs(ctx).getString(pkg, null))
        return if (pkg == currentPkg && now > since) add(stored, since, now, TimeZone.getDefault()) else stored
    }

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Local calendar day of [now] as a day count (days since 1970-01-01 in [zone]). */
    internal fun today(now: Long, zone: TimeZone): Long =
        Math.floorDiv(now + zone.getOffset(now), DAY_MS)

    /** First millisecond of the local day after [day]. */
    private fun nextMidnight(day: Long, zone: TimeZone): Long {
        val c = Calendar.getInstance(zone)
        c.clear()
        c.set(1970, Calendar.JANUARY, 1)
        c.add(Calendar.DAY_OF_YEAR, (day + 1).toInt())
        return c.timeInMillis
    }

    /** Adds the span [from, to) to [days], split at local midnights. */
    internal fun add(days: Map<Long, Long>, from: Long, to: Long, zone: TimeZone): Map<Long, Long> {
        val out = days.toMutableMap()
        var start = from
        while (start < to) {
            val day = today(start, zone)
            val end = nextMidnight(day, zone).let { if (it <= start) to else minOf(to, it) }
            out[day] = (out[day] ?: 0L) + (end - start)
            start = end
        }
        return out
    }

    internal fun encode(days: Map<Long, Long>): String =
        days.entries.sortedBy { it.key }.joinToString(";") { "${it.key}:${it.value}" }

    internal fun decode(text: String?): Map<Long, Long> {
        if (text.isNullOrBlank()) return emptyMap()
        return text.split(';').mapNotNull { part ->
            val (d, ms) = part.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
            val day = d.toLongOrNull() ?: return@mapNotNull null
            val value = ms.toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
            day to value
        }.toMap()
    }
}
