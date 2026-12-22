// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.owbua.flauncher.data.AppColors
import io.github.owbua.flauncher.data.AppEntry
import io.github.owbua.flauncher.data.arrange
import io.github.owbua.flauncher.data.Folder
import io.github.owbua.flauncher.data.decodeFolders
import io.github.owbua.flauncher.data.encodeFolders
import io.github.owbua.flauncher.ui.AppMenu
import io.github.owbua.flauncher.ui.FolderScreen
import io.github.owbua.flauncher.ui.HomeScreen
import io.github.owbua.flauncher.ui.FlauncherTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi")
@OptIn(ExperimentalTestApi::class)
class BehaviourTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val blank = androidx.compose.ui.graphics.ImageBitmap(16, 9)

    private fun app(name: String) = AppEntry(
        key = name, label = name, packageName = name, component = null, leanback = true,
        tile = blank, colors = AppColors(Color.Red, Color.Blue, Color.Green),
    )

    private val apps = listOf("Alpha", "Bravo", "Charlie", "Delta", "Echo", "Foxtrot", "Golf").map(::app)

    @Test
    fun arrangeKeepsOrderAndAppendsNewAppsAlphabetically() {
        val result = arrange(apps, order = listOf("Echo", "Alpha"), hidden = setOf("Bravo"))
        assertEquals(listOf("Echo", "Alpha", "Charlie", "Delta", "Foxtrot", "Golf"), result.map { it.key })
    }

    private fun launch(): LauncherState {
        lateinit var state: LauncherState
        rule.activityRule.scenario.onActivity { state = LauncherState(it) }
        state.prefs.reduceMotion = true
        state.prefs.columns = 5
        state.prefs.order = emptyList()
        state.prefs.hidden = emptySet()
        state.prefs.folders = emptyList()
        state.replaceApps(apps)
        rule.setContent {
            FlauncherTheme {
                HomeScreen(state)
                state.openFolderId?.let { FolderScreen(state, it, hidden = false) }
                state.menuFor?.let { AppMenu(state, it) }
            }
        }
        rule.mainClock.advanceTimeBy(1000)
        rule.waitForIdle()
        return state
    }

    @Test
    fun menuKeyOpensOptionsAndMoveReorders() {
        val state = launch()
        rule.onRoot().performKeyInput { pressKey(Key.Menu) }
        rule.waitForIdle()
        assertNotNull(state.menuFor)
        assertEquals("Alpha", state.menuFor?.key)

        // Start moving Alpha and push it one to the right and one row down.
        state.menuFor = null
        state.movingKey = "Alpha"
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitForIdle()
        assertEquals(listOf("Bravo", "Alpha", "Charlie"), state.visibleApps.take(3).map { it.key })
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        rule.waitForIdle()
        assertEquals("Alpha", state.visibleApps[6].key)
        rule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.waitForIdle()
        assertNull(state.movingKey)
    }

    @Test
    fun hidingTheFocusedAppKeepsFocusInTheGrid() {
        val state = launch()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) } // focus Bravo
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.Menu) }
        rule.waitForIdle()
        assertEquals("Bravo", state.menuFor?.key)
        state.menuFor = null
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        state.hide(state.visibleApps[1])
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        assertEquals(6, state.visibleApps.size)
        // Focus moved to the app that took Bravo's place: Menu opens it.
        rule.onRoot().performKeyInput { pressKey(Key.Menu) }
        rule.waitForIdle()
        assertEquals("Charlie", state.menuFor?.key)
        state.unhide("Bravo")
        assertEquals("Bravo", state.visibleApps[1].key)
    }

    @Test
    fun resetReturnsToFirstTile() {
        val state = launch()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitForIdle()
        rule.runOnIdle { state.requestReset() }
        rule.mainClock.advanceTimeBy(1000)
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.Menu) }
        rule.waitForIdle()
        assertEquals("Alpha", state.menuFor?.key)
    }

    @Test
    fun resetWhileMenuIsOpenOverridesPreviousFocus() {
        val state = launch()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.Menu) }
        rule.waitForIdle()
        assertEquals("Bravo", state.menuFor?.key)
        rule.runOnIdle { state.requestReset() }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        assertNull(state.menuFor)
        rule.onRoot().performKeyInput { pressKey(Key.Menu) }
        rule.waitForIdle()
        assertEquals("Alpha", state.menuFor?.key)
    }

    @Test
    fun firstAppSubtitleRefreshesAfterReturn() {
        val state = launch()
        val never = rule.activity.getString(R.string.never_opened)
        rule.onNodeWithText(never).assertExists()
        rule.runOnIdle {
            state.prefs.markLaunched("Alpha")
            state.onResume()
        }
        rule.mainClock.advanceTimeBy(1000)
        rule.waitForIdle()
        rule.onNodeWithText(never).assertDoesNotExist()
    }

    @Test
    fun hiddenAppKeepsItsPlaceWhenOtherAppsMove() {
        val state = launch()
        rule.runOnIdle {
            state.hide(apps[1])
            state.move("Delta", Direction.RIGHT)
            state.unhide("Bravo")
            assertEquals(
                listOf("Alpha", "Bravo", "Charlie", "Echo", "Delta", "Foxtrot", "Golf"),
                state.visibleApps.map { it.key },
            )
        }
    }

    @Test
    fun foldersSurviveEncodingAndKeepEachAppInOneFolder() {
        val folders = listOf(Folder("f1", "Spiele\tneu", listOf("a", "b")), Folder("f2", "Musik", listOf("b", "c")))
        val decoded = decodeFolders(encodeFolders(folders))
        assertEquals(listOf("Spiele neu", "Musik"), decoded.map { it.name })
        assertEquals(listOf(listOf("a", "b"), listOf("c")), decoded.map { it.apps })
        assertEquals(emptyList<Folder>(), decodeFolders(""))
    }

    private fun keys(state: LauncherState) = state.visibleApps.map { it.key }

    @Test
    fun folderTakesThePlaceOfItsFirstAppAndCollectsOthers() {
        val state = launch()
        rule.runOnIdle {
            val folder = state.createFolder(apps[1])!!
            assertEquals(listOf("Alpha", folder.key, "Charlie", "Delta", "Echo", "Foxtrot", "Golf"), keys(state))
            state.moveToFolder(apps[4], folder.id)
            state.moveToFolder(apps[0], folder.id)
            assertEquals(listOf(folder.key, "Charlie", "Delta", "Foxtrot", "Golf"), keys(state))
            assertEquals(listOf("Bravo", "Echo", "Alpha"), state.folderContents.getValue(folder.id).map { it.key })
            assertEquals(rule.activity.getString(R.string.folder_default), state.visibleApps[0].label)

            // Taking an app out puts it right after the folder.
            state.removeFromFolder(apps[4])
            assertEquals(listOf(folder.key, "Echo", "Charlie"), keys(state).take(3))

            // Dissolving puts the apps back where the folder was.
            state.dissolveFolder(folder.id)
            assertEquals(listOf("Bravo", "Alpha", "Echo", "Charlie"), keys(state).take(4))
            assertEquals(emptyList<Folder>(), state.prefs.folders)
        }
    }

    @Test
    fun removingTheLastAppDeletesTheFolder() {
        val state = launch()
        rule.runOnIdle {
            val folder = state.createFolder(apps[2])!!
            state.openFolderId = folder.id
            state.removeFromFolder(apps[2])
            assertEquals(emptyList<Folder>(), state.prefs.folders)
            assertNull(state.openFolderId)
            assertEquals(apps.map { it.key }, keys(state))
        }
    }

    @Test
    fun folderOpensWithOkAndItsAppsMoveInside() {
        val state = launch()
        lateinit var folder: Folder
        rule.runOnIdle {
            folder = state.createFolder(apps[0])!!
            state.moveToFolder(apps[1], folder.id)
            state.moveToFolder(apps[2], folder.id)
            state.renameFolder(folder.id, "  Spiele \n")
        }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        assertEquals("Spiele", state.visibleApps[0].label)
        rule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        assertEquals(folder.id, state.openFolderId)

        // Focus is on the first app inside: ☰ opens its options.
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight); pressKey(Key.Menu) }
        rule.waitForIdle()
        assertEquals("Bravo", state.menuFor?.key)
        rule.runOnIdle {
            state.menuFor = null
            state.movingKey = "Bravo"
        }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitForIdle()
        assertEquals(listOf("Alpha", "Charlie", "Bravo"), state.folderContents.getValue(folder.id).map { it.key })
        // The home screen is untouched.
        assertEquals(listOf(folder.key, "Delta", "Echo", "Foxtrot", "Golf"), keys(state))
        rule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        rule.waitForIdle()
        assertNull(state.movingKey)
    }

    @Test
    fun hiddenAppStaysInItsFolder() {
        val state = launch()
        rule.runOnIdle {
            val folder = state.createFolder(apps[3])!!
            state.moveToFolder(apps[5], folder.id)
            state.hide(apps[5])
            assertEquals(listOf("Delta"), state.folderContents.getValue(folder.id).map { it.key })
            state.unhide("Foxtrot")
            assertEquals(listOf("Delta", "Foxtrot"), state.folderContents.getValue(folder.id).map { it.key })
            assertEquals(listOf("Alpha", "Bravo", "Charlie", folder.key, "Echo", "Golf"), keys(state))
        }
    }
}
