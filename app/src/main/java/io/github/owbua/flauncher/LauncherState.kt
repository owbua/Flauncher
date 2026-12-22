// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Rect
import io.github.owbua.flauncher.data.AppEntry
import io.github.owbua.flauncher.data.AppRepository
import io.github.owbua.flauncher.data.Folder
import io.github.owbua.flauncher.data.TileArt
import androidx.compose.ui.graphics.ImageBitmap
import android.content.pm.ApplicationInfo
import android.os.Build
import io.github.owbua.flauncher.data.InternalTile
import io.github.owbua.flauncher.data.Prefs
import io.github.owbua.flauncher.data.arrange
import io.github.owbua.flauncher.home.HomeLauncher
import io.github.owbua.flauncher.home.SystemScreens
import io.github.owbua.flauncher.home.ObtainiumUpdates
import io.github.owbua.flauncher.home.HomeRedirectService

enum class Direction { LEFT, RIGHT, UP, DOWN }

const val VPN_APP = "com.tailscale.ipn"
private const val SETTINGS_ARRIVAL_WINDOW_MS = 4_000L

/** UI state + actions of the launcher. Owned by [MainActivity]. */
class LauncherState(private val activity: Activity) {

    val prefs = Prefs(activity)
    private val repo = AppRepository(activity)

    var allApps by mutableStateOf<List<AppEntry>>(emptyList())
        private set
    var loaded by mutableStateOf(false)
        private set

    /** Installed, not hidden apps of each folder, in folder order. */
    val folderContents by derivedStateOf {
        val byKey = allApps.associateBy { it.key }
        val hidden = prefs.hidden
        prefs.folders.associate { f -> f.id to f.apps.mapNotNull { byKey[it] }.filter { it.key !in hidden } }
    }

    /** The home screen grid with hidden apps, in saved order: apps outside folders, and folders. */
    private val topLevel by derivedStateOf {
        val inFolders = prefs.folders.flatMapTo(HashSet()) { it.apps }
        val installed = allApps.mapTo(HashSet()) { it.key }
        val folderTiles = prefs.folders
            .filter { f -> f.apps.any { it in installed } }
            .map { f -> folderEntry(f, folderContents[f.id].orEmpty()) }
        arrange(allApps.filter { it.key !in inFolders } + folderTiles, prefs.order, emptySet())
    }

    val visibleApps by derivedStateOf {
        topLevel.filter { it.key !in prefs.hidden && (it.folderId == null || !folderContents[it.folderId].isNullOrEmpty()) }
    }
    val hiddenApps by derivedStateOf {
        allApps.filter { it.key in prefs.hidden }.sortedBy { it.label.lowercase() }
    }

    /** Folder whose apps are shown (its id). */
    var openFolderId by mutableStateOf<String?>(null)
    /** App for which a target folder is being picked. */
    var pickFolderFor by mutableStateOf<AppEntry?>(null)
    /** Folder being renamed (its id). */
    var renameFolderId by mutableStateOf<String?>(null)

    /** Something covers the home grid, so its tiles must not take focus. */
    val overlayOpen: Boolean
        get() = menuFor != null || settingsOpen || openFolderId != null || pickFolderFor != null || renameFolderId != null

    /** App whose options sheet is open. */
    private var _menuFor by mutableStateOf<AppEntry?>(null)
    var menuFor: AppEntry?
        get() = _menuFor
        set(value) {
            if (value != null) {
                lastMenuApp = value
                if (!prefs.shelfHintDone) prefs.shelfHintDone = true
            }
            _menuFor = value
        }
    /** Last app the options sheet was shown for (used for the fade-out). */
    var lastMenuApp: AppEntry? = null
        private set
    /** Key of the app currently being moved ("wiggle mode"). */
    var movingKey by mutableStateOf<String?>(null)
    var settingsOpen by mutableStateOf(false)

    /** Incremented to make the home screen jump back to the first app. */
    var resetSignal by mutableIntStateOf(0)
        private set
    /** Incremented on every resume so status texts refresh. */
    var resumeTick by mutableIntStateOf(0)
        private set

    suspend fun reload() {
        allApps = repo.loadApps(allApps)
        loaded = true
    }

    fun onResume() { resumeTick++ }

    /** For screenshot tests / previews: show a fixed set of apps. */
    @androidx.annotation.VisibleForTesting
    fun replaceApps(apps: List<AppEntry>) {
        allApps = apps
        loaded = true
    }

    fun requestReset() {
        menuFor = null
        movingKey = null
        settingsOpen = false
        closeOverlays()
        resetSignal++
    }

    fun closeOverlays() {
        openFolderId = null
        pickFolderFor = null
        renameFolderId = null
    }

    // --- launching -------------------------------------------------------

    fun open(app: AppEntry, sourceBounds: Rect?) {
        app.folderId?.let { openFolderId = it; return }
        when (app.internal) {
            InternalTile.FLAUNCHER_SETTINGS -> { settingsOpen = true; return }
            InternalTile.SYSTEM_SETTINGS -> {
                openSystemSettings()
                return
            }
            null -> Unit
        }
        val intent = repo.launchIntent(app) ?: return
        if (start(intent, sourceBounds)) prefs.markLaunched(app.key)
    }

    private fun start(intent: Intent, bounds: Rect?): Boolean = try {
        val opts = bounds?.let {
            ActivityOptions.makeScaleUpAnimation(
                activity.window.decorView,
                it.left.toInt(), it.top.toInt(), it.width.toInt(), it.height.toInt(),
            ).toBundle()
        }
        activity.startActivity(intent, opts)
        true
    } catch (e: Exception) {
        Log.w(HomeLauncher.TAG, "Cannot start $intent", e)
        Toast.makeText(activity, R.string.cannot_open, Toast.LENGTH_SHORT).show()
        false
    }

    fun openAppInfo(app: AppEntry) {
        val pkg = app.packageName ?: return
        start(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            null,
        )
    }

    fun uninstall(app: AppEntry) {
        val pkg = app.packageName ?: return
        @Suppress("DEPRECATION")
        start(Intent(Intent.ACTION_UNINSTALL_PACKAGE, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), null)
    }

    /** The top-level Fire TV settings menu, see [SystemScreens.rootSettingsIntent]. */
    fun openSystemSettings() {
        val (intent, viaAmazonLauncher) = SystemScreens.rootSettingsIntent(activity) ?: run {
            Toast.makeText(activity, R.string.cannot_open, Toast.LENGTH_SHORT).show()
            return
        }
        // The menu lives inside Amazon's launcher: keep the Home redirect from
        // replacing it with Flauncher right away – for this one arrival only, so ⌂ Home
        // pressed in the menu still leads back to Flauncher.
        if (viaAmazonLauncher) HomeRedirectService.allowNextAmazonHome(SETTINGS_ARRIVAL_WINDOW_MS)
        if (!start(intent, null) && viaAmazonLauncher) HomeRedirectService.allowNextAmazonHome(0)
    }

    fun openWifiSettings() {
        val i = SystemScreens.wifiIntent(activity)
        if (i == null) Toast.makeText(activity, R.string.cannot_open, Toast.LENGTH_SHORT).show() else start(i, null)
    }

    /** The VPN app (Tailscale by default). */
    fun openVpnApp() {
        val pkg = VPN_APP
        val pm = activity.packageManager
        val i = (pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg))
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (i == null) {
            Toast.makeText(activity, activity.getString(R.string.app_not_installed, "Tailscale"), Toast.LENGTH_SHORT).show()
        } else if (start(i, null)) {
            prefs.markLaunched(pkg)
        }
    }

    /** Obtainium (Play-less app updater), regular or F-Droid build. */
    fun openObtainium() {
        val pm = activity.packageManager
        val intent = listOf(ObtainiumUpdates.PACKAGE, ObtainiumUpdates.PACKAGE + ".fdroid").firstNotNullOfOrNull { pkg ->
            pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
        }?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent == null) {
            Toast.makeText(activity, activity.getString(R.string.app_not_installed, "Obtainium"), Toast.LENGTH_SHORT).show()
            return
        }
        if (start(intent, null)) ObtainiumUpdates.onObtainiumOpened(activity)
    }

    fun openAmazonHome() {
        if (!HomeLauncher.openAmazonHome(activity)) {
            Toast.makeText(activity, R.string.cannot_open, Toast.LENGTH_SHORT).show()
        }
    }

    // --- arranging -------------------------------------------------------

    fun move(key: String, dir: Direction) {
        val folder = openFolderId?.let { id -> prefs.folders.find { it.id == id } }?.takeIf { key in it.apps }
        val list = (if (folder != null) folderContents[folder.id].orEmpty() else visibleApps).map { it.key }.toMutableList()
        val from = list.indexOf(key)
        if (from < 0) return
        val cols = prefs.columns
        val to = when (dir) {
            Direction.LEFT -> from - 1
            Direction.RIGHT -> from + 1
            Direction.UP -> from - cols
            Direction.DOWN -> from + cols
        }.coerceIn(0, list.lastIndex)
        if (to == from) return
        list.removeAt(from)
        list.add(to, key)
        if (folder != null) saveFolderOrder(folder, list) else saveOrder(list)
    }

    private fun saveOrder(visibleKeys: List<String>) {
        // Fill only the visible slots, leaving each hidden app (and each folder
        // without visible apps) at its original index.
        val visible = visibleKeys.toHashSet()
        val moved = visibleKeys.iterator()
        prefs.order = topLevel.map { if (it.key in visible) moved.next() else it.key }
    }

    private fun saveFolderOrder(folder: Folder, visibleKeys: List<String>) {
        val visible = visibleKeys.toHashSet()
        val moved = visibleKeys.iterator()
        val apps = folder.apps.map { if (it in visible) moved.next() else it }
        prefs.folders = prefs.folders.map { if (it.id == folder.id) it.copy(apps = apps) else it }
    }

    fun hide(app: AppEntry) {
        if (app.internal == InternalTile.FLAUNCHER_SETTINGS) return // never lock the user out
        if (app.folderId != null) return
        // Freeze the current order first so un-hiding puts the app back in place.
        prefs.order = frozenOrder()
        prefs.hidden = prefs.hidden + app.key
    }

    fun unhide(key: String) {
        prefs.hidden = prefs.hidden - key
    }

    fun resetOrder() {
        prefs.order = emptyList()
    }

    // --- folders ---------------------------------------------------------

    private val folderTileCache = HashMap<String, Pair<List<ImageBitmap>, ImageBitmap>>()

    private fun folderEntry(folder: Folder, apps: List<AppEntry>): AppEntry {
        val tiles = apps.take(TileArt.FOLDER_PREVIEW).map { it.tile }
        val colors = apps.firstOrNull()?.colors ?: AppRepository.DEFAULT_COLORS
        val cached = folderTileCache[folder.id]
        val tile = if (cached != null && cached.first.size == tiles.size && cached.first.indices.all { cached.first[it] === tiles[it] }) {
            cached.second
        } else {
            TileArt.folder(tiles, colors.primary).also { folderTileCache[folder.id] = tiles to it }
        }
        return AppEntry(
            key = folder.key, label = folder.name, packageName = null, component = null, leanback = true,
            tile = tile, colors = colors, folderId = folder.id,
        )
    }

    fun folder(id: String?): Folder? = id?.let { prefs.folders.find { f -> f.id == it } }

    /** The folder that holds [key], if any. */
    fun folderOf(key: String): Folder? = prefs.folders.find { key in it.apps }

    /** The home screen order with every tile in place, so changes do not reshuffle it. */
    private fun frozenOrder(): MutableList<String> = topLevel.map { it.key }.toMutableList()

    /** Saves [folders] and [order], dropping folders left empty. */
    private fun commit(folders: List<Folder>, order: List<String>) {
        val empty = folders.filter { it.apps.isEmpty() }
        val emptyKeys = empty.mapTo(HashSet()) { it.key }
        prefs.folders = folders - empty.toSet()
        prefs.order = order.filter { it !in emptyKeys }
        if (empty.any { it.id == openFolderId }) openFolderId = null
        empty.forEach { folderTileCache.remove(it.id) }
    }

    private fun foldersWithout(key: String) = prefs.folders.map { it.copy(apps = it.apps - key) }

    /** Makes a new folder with [app] in it, where the app (or its folder) was. */
    fun createFolder(app: AppEntry): Folder? {
        if (app.folderId != null) return null
        val order = frozenOrder()
        val source = folderOf(app.key)
        val ids = prefs.folders.mapTo(HashSet()) { it.id }
        var n = prefs.folders.size + 1
        while ("f$n" in ids) n++
        val folder = Folder("f$n", defaultFolderName(app), listOf(app.key))
        val at = order.indexOf(source?.key ?: app.key)
        when {
            at < 0 -> order.add(folder.key)
            source == null -> order[at] = folder.key
            else -> order.add(at + 1, folder.key)
        }
        commit(foldersWithout(app.key) + folder, order)
        return folder
    }

    /** Puts [app] at the end of folder [folderId]. */
    fun moveToFolder(app: AppEntry, folderId: String) {
        if (app.folderId != null || folder(folderId) == null || folderOf(app.key)?.id == folderId) return
        val order = frozenOrder()
        order.remove(app.key)
        commit(foldersWithout(app.key).map { if (it.id == folderId) it.copy(apps = it.apps + app.key) else it }, order)
    }

    /** Takes [app] out of its folder and puts it on the home screen right after the folder. */
    fun removeFromFolder(app: AppEntry) {
        val source = folderOf(app.key) ?: return
        val order = frozenOrder()
        order.remove(app.key)
        val at = order.indexOf(source.key)
        if (at < 0) order.add(app.key) else order.add(at + 1, app.key)
        commit(foldersWithout(app.key), order)
    }

    /** Puts all apps of the folder back on the home screen in its place. */
    fun dissolveFolder(id: String) {
        val folder = folder(id) ?: return
        val order = frozenOrder()
        val at = order.indexOf(folder.key)
        if (at < 0) order.addAll(folder.apps) else {
            order.removeAt(at)
            order.addAll(at, folder.apps)
        }
        commit(prefs.folders.map { if (it.id == id) it.copy(apps = emptyList()) else it }, order)
    }

    fun renameFolder(id: String, name: String) {
        val clean = Folder.cleanName(name)
        if (clean.isEmpty()) return
        prefs.folders = prefs.folders.map { if (it.id == id) it.copy(name = clean) else it }
    }

    /** Named after the app's category like on tvOS ("Games"), else "Folder", made unique. */
    private fun defaultFolderName(app: AppEntry): String {
        val names = activity.resources.getStringArray(R.array.folder_names)
        val category = if (Build.VERSION.SDK_INT >= 26) {
            app.packageName?.let { pkg ->
                runCatching { activity.packageManager.getApplicationInfo(pkg, 0).category }.getOrNull()
            }
        } else null
        val base = when (category) {
            ApplicationInfo.CATEGORY_VIDEO -> names[0]
            ApplicationInfo.CATEGORY_AUDIO -> names[1]
            ApplicationInfo.CATEGORY_GAME -> names[2]
            ApplicationInfo.CATEGORY_IMAGE -> names[3]
            ApplicationInfo.CATEGORY_NEWS -> names[6]
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> names[7]
            else -> activity.getString(R.string.folder_default)
        }
        val taken = prefs.folders.mapTo(HashSet()) { it.name.lowercase() }
        if (base.lowercase() !in taken) return base
        var n = 2
        while ("$base $n".lowercase() in taken) n++
        return "$base $n"
    }
}
