// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.owbua.flauncher.data.AppColors
import io.github.owbua.flauncher.data.AppEntry
import io.github.owbua.flauncher.data.AppRepository
import io.github.owbua.flauncher.data.TileArt
import io.github.owbua.flauncher.ui.AppMenu
import io.github.owbua.flauncher.ui.FolderPicker
import io.github.owbua.flauncher.ui.FolderRename
import io.github.owbua.flauncher.ui.FolderScreen
import io.github.owbua.flauncher.ui.HomeScreen
import io.github.owbua.flauncher.ui.SettingsScreen
import io.github.owbua.flauncher.ui.FlauncherTheme
import io.github.owbua.flauncher.ui.drawVpn
import io.github.owbua.flauncher.ui.drawWifi
import io.github.owbua.flauncher.ui.drawUpdates
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the launcher with fictional demo apps into docs/screenshots.
 * Run: ./gradlew testDebugUnitTest --tests '*ScreenshotTest*'
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
@OptIn(ExperimentalTestApi::class)
class ScreenshotTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun demoApps(): List<AppEntry> {
        val specs = listOf(
            Triple("Flimmer", 0xFFE50914, 0xFF221F1F),
            Triple("Röhre", 0xFFFF3D3D, 0xFF181818),
            Triple("Klangwerk", 0xFF1ED760, 0xFF0B2E17),
            Triple("Mediathek", 0xFF0A84FF, 0xFF002B5C),
            Triple("Heimkino", 0xFF5E5CE6, 0xFF1B1446),
            Triple("Jellyfisch", 0xFF8E5CF7, 0xFF00A4DC),
            Triple("Kodiak", 0xFF17B2E7, 0xFF0F2540),
            Triple("Wetter", 0xFF64D2FF, 0xFF2C5FA8),
            Triple("Podcasts", 0xFFBF5AF2, 0xFF3B0F5C),
            Triple("Fotos", 0xFFFFD60A, 0xFFFF375F),
            Triple("Downloader", 0xFFFF9F0A, 0xFF3D2200),
            Triple("VLC", 0xFFFF8800, 0xFF2B1600),
            Triple("Sportschau", 0xFF30D158, 0xFF003D1A),
        )
        val apps = specs.map { (name, c1, c2) ->
            AppEntry(
                key = "demo.$name", label = name, packageName = "demo.$name", component = null,
                leanback = true, tile = TileArt.fromBanner(banner(name, c1.toInt(), c2.toInt())),
                colors = AppColors(Color(c1), Color(c2), Color(c1).copy(alpha = 1f)),
            )
        }
        val internal = AppRepository.internalEntries(rule.activity)
        return apps + internal
    }

    private fun banner(text: String, c1: Int, c2: Int): Bitmap {
        val bmp = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 640f, 360f, c2, c1, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 640f, 360f, p)
        p.shader = null
        p.color = Color.White.toArgb()
        p.textSize = 76f
        p.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        p.textAlign = Paint.Align.CENTER
        c.drawText(text, 320f, 205f, p)
        return bmp
    }

    private fun setUp(block: (LauncherState) -> Unit = {}): LauncherState {
        lateinit var state: LauncherState
        rule.activityRule.scenario.onActivity { state = LauncherState(it) }
        state.prefs.background = "dynamic"
        state.replaceApps(demoApps())
        block(state)
        return state
    }

    private fun settle() {
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
    }

    @Test
    fun home() {
        val state = setUp { it.prefs.shelfHintDone = true }
        // The focused demo app (Flimmer): installed three days ago, watched yesterday and today.
        val now = System.currentTimeMillis()
        org.robolectric.Shadows.shadowOf(rule.activity.packageManager).installPackage(
            android.content.pm.PackageInfo().apply {
                packageName = "demo.Flimmer"
                versionName = "4.12.1"
                firstInstallTime = now - 30 * 86_400_000L
                lastUpdateTime = now - 3 * 86_400_000L
            },
        )
        val ctx = rule.activity
        io.github.owbua.flauncher.home.UsageTracker.onForeground(ctx, "demo.Flimmer", now - 86_400_000L)
        io.github.owbua.flauncher.home.UsageTracker.onScreenOff(ctx, now - 86_400_000L + 75 * 60_000L)
        io.github.owbua.flauncher.home.UsageTracker.onForeground(ctx, "demo.Flimmer", now - 3 * 3_600_000L)
        io.github.owbua.flauncher.home.UsageTracker.onScreenOff(ctx, now - 3 * 3_600_000L + 100 * 60_000L)
        rule.setContent { FlauncherTheme { Box(Modifier.fillMaxSize()) { HomeScreen(state) } } }
        settle()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        settle()
        rule.onRoot().captureRoboImage("../docs/screenshots/home.png")
    }

    @Test
    fun grid() {
        val state = setUp()
        rule.setContent { FlauncherTheme { Box(Modifier.fillMaxSize()) { HomeScreen(state) } } }
        settle()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown); pressKey(Key.DirectionRight) }
        settle()
        rule.onRoot().captureRoboImage("../docs/screenshots/grid.png")
    }

    @Test
    fun menu() {
        val state = setUp()
        rule.setContent {
            FlauncherTheme {
                Box(Modifier.fillMaxSize()) {
                    HomeScreen(state)
                    state.menuFor?.let { AppMenu(state, it) }
                }
            }
        }
        settle()
        state.menuFor = state.visibleApps[0]
        settle()
        rule.onRoot().captureRoboImage("../docs/screenshots/menu.png")
    }

    @Test
    fun settings() {
        val state = setUp { it.settingsOpen = true }
        rule.setContent {
            FlauncherTheme {
                Box(Modifier.fillMaxSize()) {
                    SettingsScreen(state)
                }
            }
        }
        settle()
        rule.onRoot().captureRoboImage("../docs/screenshots/settings.png")
    }

    @Test
    fun settingsHomeAndButtons() {
        val state = setUp { it.settingsOpen = true }
        rule.setContent { FlauncherTheme { Box(Modifier.fillMaxSize()) { SettingsScreen(state) } } }
        settle()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        settle()
        rule.onRoot().captureRoboImage("../docs/screenshots/settings-home.png")
        rule.onRoot().performKeyInput { repeat(6) { pressKey(Key.DirectionDown) }; pressKey(Key.DirectionCenter) }
        settle()
        rule.onRoot().captureRoboImage("../docs/screenshots/settings-buttons.png")
    }

    @Test
    fun folders() {
        val state = setUp { it.prefs.shelfHintDone = true }
        state.prefs.order = demoApps().map { it.key }
        val byName = state.visibleApps.associateBy { it.label }
        val folder = state.createFolder(byName.getValue("Flimmer"))!!
        state.renameFolder(folder.id, "Streaming")
        listOf("Röhre", "Mediathek", "Heimkino", "Jellyfisch", "Kodiak").forEach {
            state.moveToFolder(byName.getValue(it), folder.id)
        }
        rule.setContent {
            FlauncherTheme {
                Box(Modifier.fillMaxSize()) {
                    HomeScreen(state)
                    state.openFolderId?.let { FolderScreen(state, it, hidden = false) }
                    state.menuFor?.let { AppMenu(state, it) }
                    state.pickFolderFor?.let { FolderPicker(state, it) }
                    state.folder(state.renameFolderId)?.let { FolderRename(state, it) }
                }
            }
        }
        settle()
        rule.onRoot().captureRoboImage("../docs/screenshots/folder-shelf.png")
        rule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        settle()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        settle()
        rule.onRoot().captureRoboImage("../docs/screenshots/folder.png")
        rule.onRoot().performKeyInput { pressKey(Key.Menu) }
        settle()
        rule.onRoot().captureRoboImage("build/screenshots/folder-menu.png")
        state.menuFor = null
        state.pickFolderFor = byName.getValue("Mediathek")
        settle()
        rule.onRoot().captureRoboImage("build/screenshots/folder-picker.png")
        state.pickFolderFor = null
        state.openFolderId = null
        state.renameFolderId = folder.id
        settle()
        rule.onRoot().captureRoboImage("build/screenshots/folder-rename.png")
        state.renameFolderId = null
        state.menuFor = state.visibleApps.first()
        settle()
        rule.onRoot().captureRoboImage("build/screenshots/folder-tile-menu.png")
    }

    /** Walks across the whole grid, reloading the app list half-way like a package change does. */
    @Test
    fun walkthrough() {
        val state = setUp()
        rule.setContent { FlauncherTheme { Box(Modifier.fillMaxSize()) { HomeScreen(state) } } }
        settle()
        rule.onRoot().performKeyInput { repeat(3) { pressKey(Key.DirectionRight) }; pressKey(Key.DirectionDown) }
        settle()
        rule.onRoot().captureRoboImage("build/screenshots/walk-1.png")
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown); pressKey(Key.DirectionLeft) }
        settle()
        state.replaceApps(demoApps()) // fresh instances, same keys (package broadcast reload)
        settle()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionUp); repeat(2) { pressKey(Key.DirectionLeft) } }
        settle()
        rule.onRoot().captureRoboImage("build/screenshots/walk-2.png")
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown); pressKey(Key.DirectionRight) }
        settle()
        rule.onRoot().captureRoboImage("build/screenshots/walk-3.png")
    }

    @Test
    fun statusBar() {
        val state = setUp()
        rule.setContent { FlauncherTheme { Box(Modifier.fillMaxSize()) { HomeScreen(state) } } }
        settle()
        rule.onRoot().performKeyInput { repeat(4) { pressKey(Key.DirectionRight) }; pressKey(Key.DirectionUp) }
        settle()
        rule.onRoot().captureRoboImage("../docs/screenshots/statusbar.png")
    }

    @Test
    fun vpnIcons() {
        rule.setContent {
            FlauncherTheme {
                androidx.compose.foundation.layout.Row(
                    Modifier.background(androidx.compose.ui.graphics.Color(0xFF2B3A5C)).padding(24.dp),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(32.dp),
                ) {
                    androidx.compose.foundation.Canvas(Modifier.size(96.dp)) { drawVpn(androidx.compose.ui.graphics.Color.White, active = false) }
                    androidx.compose.foundation.Canvas(Modifier.size(96.dp)) { drawVpn(androidx.compose.ui.graphics.Color.White, active = true) }
                    androidx.compose.foundation.Canvas(Modifier.size(96.dp)) { drawWifi(androidx.compose.ui.graphics.Color.White, 2) }
                    androidx.compose.foundation.Canvas(Modifier.size(96.dp)) { drawUpdates(androidx.compose.ui.graphics.Color.White, 3) }
                }
            }
        }
        settle()
        rule.onRoot().captureRoboImage("build/screenshots/vpn-icons.png")
    }
}
