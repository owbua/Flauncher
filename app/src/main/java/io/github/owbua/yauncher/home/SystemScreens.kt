// SPDX-License-Identifier: GPL-3.0-or-later
// Settings resolution follows Home on Fire's SettingsLauncher (GPL-3.0, toolicious).
package io.github.owbua.yauncher.home

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * Opens Fire TV system screens without passing through Amazon's launcher.
 *
 * On Fire OS the generic [Settings.ACTION_SETTINGS] resolves to the Amazon
 * launcher's own settings tab. That is an Amazon home arrival, so the Home
 * redirect would immediately bring Yauncher back (the settings "flash").
 * Specific sub-pages resolve straight to com.amazon.tv.settings.v2, whose
 * side navigation then reaches every other section.
 */
object SystemScreens {

    private const val AMAZON_LAUNCHER = HomeLauncher.AMAZON_LAUNCHER

    /** Fire TV settings, landing on a page as close to the root as possible. */
    fun settingsIntent(ctx: Context): Intent? = resolve(
        ctx,
        Settings.ACTION_DEVICE_INFO_SETTINGS,
        Settings.ACTION_WIFI_SETTINGS,
        Settings.ACTION_DISPLAY_SETTINGS,
        Settings.ACTION_DATE_SETTINGS,
        Settings.ACTION_APPLICATION_SETTINGS,
        Settings.ACTION_SETTINGS, // plain Android TV devices
    )

    fun wifiIntent(ctx: Context): Intent? = resolve(
        ctx,
        Settings.ACTION_WIFI_SETTINGS,
        "android.settings.NETWORK_SETTINGS",
        Settings.ACTION_WIRELESS_SETTINGS,
    ) ?: settingsIntent(ctx)

    /** First action that resolves to anything but the Amazon launcher, as an explicit intent. */
    private fun resolve(ctx: Context, vararg actions: String): Intent? {
        val pm = ctx.packageManager
        for (action in actions) {
            @Suppress("DEPRECATION")
            val target = pm.queryIntentActivities(Intent(action), 0)
                .firstOrNull { it.activityInfo.packageName != AMAZON_LAUNCHER && it.activityInfo.exported }
                ?: continue
            return Intent(action)
                .setComponent(ComponentName(target.activityInfo.packageName, target.activityInfo.name))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return null
    }
}
