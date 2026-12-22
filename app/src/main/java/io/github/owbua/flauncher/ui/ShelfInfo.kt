// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher.ui

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import io.github.owbua.flauncher.R
import io.github.owbua.flauncher.home.UsageTracker

/** What the top shelf shows under an app's name. */
internal data class ShelfLines(
    /** Usage, last opened, or "Update available". */
    val primary: String,
    val update: Boolean,
    /** "Version 1.2 · updated 3 days ago", null for built-in tiles. */
    val details: String?,
)

/** Most recent day with use in the last week, and this week's total. */
internal data class UsageSummary(val day: Long, val dayMs: Long, val weekMs: Long)

private const val MIN_MS = 60_000L

/**
 * [daily] maps local epoch days to milliseconds in front. Picks the most recent
 * day within the last seven with at least a minute of use. The week total
 * counts from [weekStart] (the locale's first day of the week) to [today].
 */
internal fun summarizeUsage(daily: Map<Long, Long>, today: Long, weekStart: Long): UsageSummary? {
    val day = daily.filter { (d, ms) -> d in (today - 6)..today && ms >= MIN_MS }.keys.maxOrNull()
        ?: return null
    val week = daily.filterKeys { it in weekStart..today }.values.sum()
    return UsageSummary(day, daily.getValue(day), week)
}

/** Whole minutes as "1 h 40 min", "40 min", "2 h". Below a minute: "1 min". */
internal fun formatDuration(context: Context, ms: Long): String {
    val minutes = (ms / MIN_MS).coerceAtLeast(1)
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0L -> context.getString(R.string.duration_m, m)
        m == 0L -> context.getString(R.string.duration_h, h)
        else -> context.getString(R.string.duration_hm, h, m)
    }
}

/** "today", "yesterday", "3 days ago", "2 weeks ago" … for a past local day. */
internal fun relativeDay(context: Context, days: Long): String {
    val r = context.resources
    return when {
        days <= 0 -> context.getString(R.string.rel_today)
        days == 1L -> context.getString(R.string.rel_yesterday)
        days < 14 -> r.getQuantityString(R.plurals.rel_days, days.toInt(), days.toInt())
        days < 60 -> (days / 7).toInt().let { r.getQuantityString(R.plurals.rel_weeks, it, it) }
        days < 365 -> (days / 30).toInt().let { r.getQuantityString(R.plurals.rel_months, it, it) }
        else -> (days / 365).toInt().let { r.getQuantityString(R.plurals.rel_years, it, it) }
    }
}

/** First day of the current week in the user's locale, as a local epoch day. */
private fun weekStart(today: Long, now: Long): Long {
    val c = Calendar.getInstance()
    c.timeInMillis = now
    val back = (c.get(Calendar.DAY_OF_WEEK) - c.firstDayOfWeek + 7) % 7
    return today - back
}

private fun dayLabel(context: Context, day: Long, today: Long): String = when (day) {
    today -> context.getString(R.string.usage_today)
    today - 1 -> context.getString(R.string.usage_yesterday)
    else -> SimpleDateFormat("EEEE", Locale.getDefault())
        .apply { timeZone = TimeZone.getTimeZone("UTC") }
        .format(Date(day * UsageTracker.DAY_MS + UsageTracker.DAY_MS / 2))
}

/** "Today · 1 h 40 min · this week 6 h", or null without recent use. */
internal fun usageLine(context: Context, daily: Map<Long, Long>, now: Long): String? {
    val today = UsageTracker.today(now, TimeZone.getDefault())
    val weekStart = weekStart(today, now)
    val s = summarizeUsage(daily, today, weekStart) ?: return null
    val line = context.getString(R.string.usage_line, dayLabel(context, s.day, today), formatDuration(context, s.dayMs))
    // The week adds something only if other days of this week count too.
    return if (s.day >= weekStart && s.weekMs - s.dayMs >= MIN_MS) {
        context.getString(R.string.usage_line, line, context.getString(R.string.usage_week, formatDuration(context, s.weekMs)))
    } else line
}

/** "Version 0.20.1 · updated 3 days ago" from the package manager. */
internal fun detailsLine(context: Context, pkg: String, now: Long): String? {
    val info = try {
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= 33) context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
        else context.packageManager.getPackageInfo(pkg, 0)
    } catch (_: Exception) {
        return null
    }
    val zone = TimeZone.getDefault()
    val today = UsageTracker.today(now, zone)
    val parts = mutableListOf<String>()
    info.versionName?.takeIf { it.isNotBlank() }?.let { parts += context.getString(R.string.app_version, it) }
    val time = info.lastUpdateTime
    if (time > 0) {
        val ago = relativeDay(context, today - UsageTracker.today(time, zone))
        val res = if (info.lastUpdateTime > info.firstInstallTime) R.string.app_updated else R.string.app_installed
        parts += context.getString(res, ago)
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}
