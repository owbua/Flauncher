// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher.data

/**
 * A folder on the home screen, like on tvOS: it groups apps under one tile.
 * [apps] holds app keys in folder order. An app is in at most one folder.
 * Keys of apps that are uninstalled or hidden stay in the list, so the app
 * returns to its folder when it comes back.
 */
data class Folder(val id: String, val name: String, val apps: List<String>) {
    val key: String get() = keyOf(id)

    companion object {
        const val KEY_PREFIX = "folder:"
        const val MAX_NAME = 40

        fun keyOf(id: String) = KEY_PREFIX + id

        /** Folder names are one line of plain text. */
        fun cleanName(name: String): String =
            name.replace(Regex("[\\t\\r\\n]+"), " ").trim().take(MAX_NAME).trim()
    }
}

/** One folder per line: id, name and app keys, separated by tabs. */
fun encodeFolders(folders: List<Folder>): String =
    folders.joinToString("\n") { f -> (listOf(f.id, Folder.cleanName(f.name)) + f.apps).joinToString("\t") }

fun decodeFolders(text: String?): List<Folder> {
    val seenApps = HashSet<String>()
    val seenIds = HashSet<String>()
    return text.orEmpty().split('\n').mapNotNull { line ->
        val parts = line.split('\t')
        if (parts.size < 2 || parts[0].isBlank() || !seenIds.add(parts[0])) return@mapNotNull null
        // An app can only live in one folder; the first one wins.
        val apps = parts.drop(2).filter { it.isNotBlank() && seenApps.add(it) }
        Folder(parts[0], parts[1], apps)
    }
}
