// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import io.github.owbua.flauncher.data.AppRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class AppRepositoryTest {
    @Test
    fun onlyReusesTilesFromTheLastSnapshotOfTheSameVersion() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val pm = shadowOf(context.packageManager)
        val pkg = "example.tv"
        val component = ComponentName(pkg, "$pkg.Main")
        pm.addActivityIfNotPresent(component)
        pm.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER) },
        )
        val repo = AppRepository(context)
        val first = repo.loadApps(emptyList()).single { it.key == pkg }
        val unchanged = repo.loadApps(listOf(first)).single { it.key == pkg }
        assertSame(first.tile, unchanged.tile)

        val outdated = first.copy(lastUpdateTime = first.lastUpdateTime - 1)
        val updated = repo.loadApps(listOf(outdated)).single { it.key == pkg }
        assertNotSame(first.tile, updated.tile)

        // After removal there is no previous entry, even for a reinstall of the same version.
        val reinstalled = repo.loadApps(emptyList()).single { it.key == pkg }
        assertNotSame(updated.tile, reinstalled.tile)
    }
}
