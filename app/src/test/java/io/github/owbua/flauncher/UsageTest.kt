// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.owbua.flauncher.home.UsageTracker
import io.github.owbua.flauncher.ui.formatDuration
import io.github.owbua.flauncher.ui.relativeDay
import io.github.owbua.flauncher.ui.summarizeUsage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UsageTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val berlin = TimeZone.getTimeZone("Europe/Berlin")
    private val min = 60_000L
    private val hour = 60 * min

    @Test
    fun splitsSessionsAtLocalMidnight() {
        // 2026-12-20 23:30 to 2026-12-21 00:45 in Berlin (UTC+1).
        val start = 1_797_805_800_000L // 2026-12-20T22:30:00Z
        val day = UsageTracker.today(start, berlin)
        val out = UsageTracker.add(emptyMap(), start, start + 75 * min, berlin)
        assertEquals(mapOf(day to 30 * min, day + 1 to 45 * min), out)
    }

    @Test
    fun roundTripsStorage() {
        val days = mapOf(20_000L to 5_000L, 20_001L to 7_000L)
        assertEquals(days, UsageTracker.decode(UsageTracker.encode(days)))
        assertEquals(emptyMap<Long, Long>(), UsageTracker.decode("garbage;1:x;:"))
    }

    @Test
    fun countsForegroundUntilTheNextAppOrScreenOff() {
        val t = 1_797_805_800_000L
        UsageTracker.onScreenOff(ctx, t)
        UsageTracker.onForeground(ctx, "demo.kodi", t)
        UsageTracker.onForeground(ctx, "demo.vlc", t + 40 * min)
        UsageTracker.onScreenOff(ctx, t + 50 * min)
        // Standby time is not counted.
        UsageTracker.onForeground(ctx, "demo.kodi", t + 10 * hour)
        UsageTracker.onForeground(ctx, ctx.packageName, t + 10 * hour + 5 * min)
        val day = UsageTracker.today(t, TimeZone.getDefault())
        assertEquals(45 * min, UsageTracker.daily(ctx, "demo.kodi", t + 11 * hour).values.sum())
        assertEquals(10 * min, UsageTracker.daily(ctx, "demo.vlc", t + 11 * hour)[day])
    }

    @Test
    fun summarisesTheLastWeek() {
        val today = 20_000L
        val daily = mapOf(today - 2 to 100 * min, today - 3 to 20 * min, today - 9 to 5 * hour, today to 30_000L)
        val s = summarizeUsage(daily, today, weekStart = today - 3)!!
        assertEquals(today - 2, s.day) // today's 30 s are below a minute
        assertEquals(100 * min, s.dayMs)
        assertEquals(100 * min + 20 * min + 30_000L, s.weekMs)
        assertNull(summarizeUsage(mapOf(today - 7 to hour), today, today - 3))
    }

    @Test
    @Config(qualifiers = "de")
    fun formatsGerman() {
        assertEquals("1 Std. 40 Min.", formatDuration(ctx, 100 * min))
        assertEquals("2 Std.", formatDuration(ctx, 2 * hour))
        assertEquals("1 Min.", formatDuration(ctx, 10_000L))
        assertEquals("gestern", relativeDay(ctx, 1))
        assertEquals("vor 3 Tagen", relativeDay(ctx, 3))
        assertEquals("vor 3 Wochen", relativeDay(ctx, 21))
    }
}
