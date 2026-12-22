// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher.home

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Opens Flauncher right after boot. Background activity starts are only
 * allowed because our accessibility service is bound by the system, so this
 * does nothing while the service is off.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != "android.intent.action.QUICKBOOT_POWERON") return
        val prefs = RedirectPrefs(context)
        if (!prefs.isHijackEnabled || !prefs.launchOnBoot) return
        if (!AccessibilityHelper.isOurServiceEnabled(context)) return
        HomeLauncher.launchSelf(context, reset = true)
    }
}
