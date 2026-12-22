// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher.data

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

    // --- Appearance ----------------------------------------------------------
    var background by string(KEY_BACKGROUND, Backgrounds.DYNAMIC)
    var columns by int(KEY_COLUMNS, 5)
    var showClock by bool(KEY_SHOW_CLOCK, true)
    var labelsAlways by bool(KEY_LABELS_ALWAYS, false)
    var reduceMotion by bool(KEY_REDUCE_MOTION, false)
    /** The options menu has been opened once, so the shelf no longer explains it. */
    var shelfHintDone by bool(KEY_SHELF_HINT_DONE, false)

    // --- Apps ----------------------------------------------------------------
    var order: List<String> by stringList(KEY_ORDER)
    var hidden: Set<String> by stringSet(KEY_HIDDEN)
    var folders: List<Folder> by Backed(decodeFolders(sp.getString(KEY_FOLDERS, ""))) { v ->
        sp.edit { putString(KEY_FOLDERS, encodeFolders(v)) }
    }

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

    /** A Compose-observable value that writes through to storage. */
    class Backed<T>(initial: T, private val write: (T) -> Unit) {
        private var state by mutableStateOf(initial)
        operator fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): T = state
        operator fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: T) {
            state = value
            write(value)
        }
    }

    companion object {
        const val FILE = "flauncher"
        const val KEY_BACKGROUND = "background"
        const val KEY_COLUMNS = "columns"
        const val KEY_SHOW_CLOCK = "show_clock"
        const val KEY_LABELS_ALWAYS = "labels_always"
        const val KEY_REDUCE_MOTION = "reduce_motion"
        const val KEY_SHELF_HINT_DONE = "shelf_hint_done"
        const val KEY_ORDER = "order"
        const val KEY_HIDDEN = "hidden"
        const val KEY_FOLDERS = "folders"
        private const val PREFIX_LAST = "last_"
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
