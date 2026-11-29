// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.yauncher.home

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.owbua.yauncher.data.Prefs

/**
 * Opens Yauncher right after boot. Background activity starts are only
 * allowed because our accessibility service is bound by the system, so this
 * does nothing while the service is off.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != "android.intent.action.QUICKBOOT_POWERON") return
        val prefs = Prefs.raw(context)
        if (!prefs.getBoolean(Prefs.KEY_REDIRECT_HOME, true)) return
        if (!prefs.getBoolean(Prefs.KEY_LAUNCH_ON_WAKE, true)) return
        if (!AccessibilityToggle.isEnabled(context)) return
        HomeLauncher.launchSelf(context, reset = true)
    }
}
