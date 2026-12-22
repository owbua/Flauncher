// SPDX-License-Identifier: GPL-3.0-or-later
// Settings resolution follows Home on Fire's SettingsLauncher (GPL-3.0, toolicious).
package io.github.owbua.flauncher.home

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * Opens Fire TV system screens without passing through Amazon's launcher.
 *
 * On Fire OS the generic [Settings.ACTION_SETTINGS] resolves to the Amazon
 * launcher's own settings tab. That is an Amazon home arrival, so the Home
 * redirect would immediately bring Flauncher back (the settings "flash").
 * Specific sub-pages resolve straight to com.amazon.tv.settings.v2, whose
 * side navigation then reaches every other section.
 */
object SystemScreens {

    private const val AMAZON_LAUNCHER = HomeLauncher.AMAZON_LAUNCHER

    /**
     * The top-level settings menu. On the current Fire TV UI that menu is a
     * section of the Amazon launcher itself, so the caller has to tell the Home
     * redirect to leave this one arrival alone ([HomeRedirectService.requestBypass]).
     * Returns the intent and whether it targets the Amazon launcher.
     */
    fun rootSettingsIntent(ctx: Context): Pair<Intent, Boolean>? {
        @Suppress("DEPRECATION")
        val target = ctx.packageManager.queryIntentActivities(Intent(Settings.ACTION_SETTINGS), 0)
            .firstOrNull { it.activityInfo.exported } ?: return settingsIntent(ctx)?.let { it to false }
        val pkg = target.activityInfo.packageName
        val intent = Intent(Settings.ACTION_SETTINGS)
            .setComponent(ComponentName(pkg, target.activityInfo.name))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return intent to (pkg == AMAZON_LAUNCHER)
    }

    /** A settings sub-page that never passes through the Amazon launcher. */
    fun settingsIntent(ctx: Context): Intent? = resolve(
        ctx,
        Settings.ACTION_DEVICE_INFO_SETTINGS,
        Settings.ACTION_WIFI_SETTINGS,
        Settings.ACTION_DISPLAY_SETTINGS,
        Settings.ACTION_DATE_SETTINGS,
        Settings.ACTION_APPLICATION_SETTINGS,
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
