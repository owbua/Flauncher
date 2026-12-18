// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.yauncher

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import io.github.owbua.yauncher.data.AppColors
import io.github.owbua.yauncher.data.AppEntry
import io.github.owbua.yauncher.data.arrange
import io.github.owbua.yauncher.ui.AppMenu
import io.github.owbua.yauncher.ui.HomeScreen
import io.github.owbua.yauncher.ui.YauncherTheme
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
        state.replaceApps(apps)
        rule.setContent {
            YauncherTheme {
                HomeScreen(state)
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
}
