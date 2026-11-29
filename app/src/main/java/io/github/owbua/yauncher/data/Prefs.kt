// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.yauncher.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/**
 * All user settings. Backed by SharedPreferences so the accessibility service
 * (same process) can read them without any extra plumbing, and mirrored into
 * Compose state so the UI recomposes when something changes.
 */
class Prefs(context: Context) {

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // --- Home button ---------------------------------------------------------
    var redirectHome by bool(KEY_REDIRECT_HOME, true)
    var backOnAmazonHome by bool(KEY_BACK_ON_AMAZON, true)
    var launchOnWake by bool(KEY_LAUNCH_ON_WAKE, true)

    // --- Appearance ----------------------------------------------------------
    var background by string(KEY_BACKGROUND, Backgrounds.DYNAMIC)
    var columns by int(KEY_COLUMNS, 5)
    var showClock by bool(KEY_SHOW_CLOCK, true)
    var labelsAlways by bool(KEY_LABELS_ALWAYS, false)
    var reduceMotion by bool(KEY_REDUCE_MOTION, false)

    // --- Apps ----------------------------------------------------------------
    var order: List<String> by stringList(KEY_ORDER)
    var hidden: Set<String> by stringSet(KEY_HIDDEN)

    fun lastLaunched(key: String): Long = sp.getLong(PREFIX_LAST + key, 0L)
    fun markLaunched(key: String) = sp.edit { putLong(PREFIX_LAST + key, System.currentTimeMillis()) }

    // --- tiny delegate helpers ----------------------------------------------

    private fun bool(key: String, def: Boolean) = Backed(
        sp.getBoolean(key, def)
    ) { v -> sp.edit { putBoolean(key, v) } }

    private fun int(key: String, def: Int) = Backed(
        sp.getInt(key, def)
    ) { v -> sp.edit { putInt(key, v) } }

    private fun string(key: String, def: String) = Backed(
        sp.getString(key, def) ?: def
    ) { v -> sp.edit { putString(key, v) } }

    private fun stringList(key: String) = Backed(
        sp.getString(key, "").orEmpty().split('\n').filter { it.isNotBlank() }
    ) { v -> sp.edit { putString(key, v.joinToString("\n")) } }

    private fun stringSet(key: String) = Backed(
        sp.getStringSet(key, emptySet()).orEmpty().toSet()
    ) { v -> sp.edit { putStringSet(key, v) } }

    class Backed<T>(initial: T, private val write: (T) -> Unit) {
        private var state by mutableStateOf(initial)
        operator fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): T = state
        operator fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: T) {
            state = value
            write(value)
        }
    }

    companion object {
        const val FILE = "yauncher"
        const val KEY_REDIRECT_HOME = "redirect_home"
        const val KEY_BACK_ON_AMAZON = "back_on_amazon_home"
        const val KEY_LAUNCH_ON_WAKE = "launch_on_wake"
        const val KEY_BACKGROUND = "background"
        const val KEY_COLUMNS = "columns"
        const val KEY_SHOW_CLOCK = "show_clock"
        const val KEY_LABELS_ALWAYS = "labels_always"
        const val KEY_REDUCE_MOTION = "reduce_motion"
        const val KEY_ORDER = "order"
        const val KEY_HIDDEN = "hidden"
        private const val PREFIX_LAST = "last_"

        /** Raw access for the service / boot receiver (no Compose state needed). */
        fun raw(context: Context): SharedPreferences =
            context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    }
}

object Backgrounds {
    const val DYNAMIC = "dynamic"
    const val AURORA = "aurora"
    const val MIDNIGHT = "midnight"
    const val GRAPHITE = "graphite"
    const val OCEAN = "ocean"
    const val SUNSET = "sunset"
    val ALL = listOf(DYNAMIC, AURORA, MIDNIGHT, GRAPHITE, OCEAN, SUNSET)
}
