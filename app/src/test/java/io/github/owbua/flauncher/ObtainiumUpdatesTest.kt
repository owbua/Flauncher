// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher

import android.app.Notification
import android.view.accessibility.AccessibilityEvent
import androidx.test.core.app.ApplicationProvider
import io.github.owbua.flauncher.home.ObtainiumUpdates
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Messages as Obtainium (assets/translations) builds them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ObtainiumUpdatesTest {

    @Test
    fun countsFromObtainiumMessages() {
        val c = ObtainiumUpdates::countFromMessage
        assertEquals(1, c("Kodi has an update."))
        assertEquals(2, c("Kodi and 1 more app have updates."))
        assertEquals(6, c("Kodi and 5 more apps have updates."))
        assertEquals(1, c("Kodi hat eine Aktualisierung."))
        assertEquals(4, c("Jellyfin und 3 weitere Apps können aktualisiert werden."))
        assertEquals(1, c("1Password has an update."))
        assertEquals(3, c("Kodi 21.1 and 2 more apps have updates."))
        assertEquals(0, c(""))
    }

    private fun event(pkg: String, channel: String, text: String) = AccessibilityEvent.obtain(
        AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED
    ).apply {
        packageName = pkg
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        parcelableData = Notification.Builder(ctx, channel)
            .setContentTitle("Updates available").setContentText(text).build()
    }

    @Test
    fun followsNotificationsAndOpening() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        ObtainiumUpdates.onObtainiumOpened(ctx)
        assertEquals(0, ObtainiumUpdates.count)

        ObtainiumUpdates.onNotificationEvent(ctx, event("dev.imranr.obtainium", "UPDATES_AVAILABLE", "Kodi and 2 more apps have updates."))
        assertEquals(3, ObtainiumUpdates.count)

        // Other apps and other Obtainium channels are ignored.
        ObtainiumUpdates.onNotificationEvent(ctx, event("com.example", "UPDATES_AVAILABLE", "x has an update."))
        ObtainiumUpdates.onNotificationEvent(ctx, event("dev.imranr.obtainium", "BG_UPDATE_CHECK", "Checking…"))
        assertEquals(3, ObtainiumUpdates.count)

        // Opening Obtainium clears it; an F-Droid build is recognised too.
        ObtainiumUpdates.onObtainiumOpened(ctx)
        assertEquals(0, ObtainiumUpdates.count)
        ObtainiumUpdates.onNotificationEvent(ctx, event("dev.imranr.obtainium.fdroid", "UPDATES_AVAILABLE", "Kodi has an update."))
        assertEquals(1, ObtainiumUpdates.count)

        // Background-installed updates clear it as well.
        ObtainiumUpdates.onNotificationEvent(ctx, event("dev.imranr.obtainium", "APPS_UPDATED", "Kodi was updated to 22."))
        assertEquals(0, ObtainiumUpdates.count)
    }

    @Test
    fun recognisesTheNamedApp() {
        val n = ObtainiumUpdates::namesApp
        assertEquals(true, n("Kodi has an update.", "Kodi"))
        assertEquals(true, n("Jellyfin und 3 weitere Apps können aktualisiert werden.", "Jellyfin"))
        // Obtainium's name may be longer or shorter than the launcher label.
        assertEquals(true, n("jellyfin-androidtv has an update.", "Jellyfin"))
        assertEquals(true, n("Kodi hat eine Aktualisierung.", "Kodi Media Center"))
        assertEquals(false, n("Kodi and 2 more apps have updates.", "VLC"))
        assertEquals(false, n("Kodi has an update.", "TV"))
        // Unknown language: the message has to start with the label.
        assertEquals(true, n("Kodi a une mise à jour.", "Kodi"))
        assertEquals(false, n("", "Kodi"))
    }

    @Test
    fun mentionsOnlyUntilTheAppIsUpdated() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        ObtainiumUpdates.onNotificationEvent(ctx, event("dev.imranr.obtainium", "UPDATES_AVAILABLE", "Kodi and 1 more app have updates."))
        assertEquals(true, ObtainiumUpdates.mentions("Kodi", 0L))
        assertEquals(false, ObtainiumUpdates.mentions("VLC", 0L))
        // Installed after the notification: no longer pending.
        assertEquals(false, ObtainiumUpdates.mentions("Kodi", System.currentTimeMillis() + 1_000))
        ObtainiumUpdates.onObtainiumOpened(ctx)
        assertEquals(false, ObtainiumUpdates.mentions("Kodi", 0L))
    }
}
