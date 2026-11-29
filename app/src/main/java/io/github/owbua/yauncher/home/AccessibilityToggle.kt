// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.yauncher.home

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * Reads / writes the list of enabled accessibility services.
 *
 * Fire OS often hides or breaks Settings → Accessibility. Once the app has
 * been granted WRITE_SECURE_SETTINGS via adb, it can switch its own service
 * on and off (and re-enable it after an app update, which Fire OS likes to
 * turn off):
 *
 *     adb shell pm grant io.github.owbua.yauncher android.permission.WRITE_SECURE_SETTINGS
 */
object AccessibilityToggle {

    private fun component(ctx: Context) = ComponentName(ctx, HomeRedirectService::class.java)

    fun adbGrantCommand(ctx: Context) =
        "adb shell pm grant ${ctx.packageName} android.permission.WRITE_SECURE_SETTINGS"

    fun isEnabled(ctx: Context): Boolean {
        val value = Settings.Secure.getString(
            ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val me = component(ctx)
        return value.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    fun canWriteSecureSettings(ctx: Context): Boolean =
        ctx.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED

    /** @return true if the setting was written. */
    fun setEnabled(ctx: Context, enabled: Boolean): Boolean {
        if (!canWriteSecureSettings(ctx)) return false
        return try {
            val cr = ctx.contentResolver
            val me = component(ctx)
            val current = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                .orEmpty().split(':').filter { it.isNotBlank() }
            val others = current.filter { ComponentName.unflattenFromString(it) != me }
            val updated = if (enabled) others + me.flattenToShortString() else others
            Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, updated.joinToString(":"))
            if (enabled) Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
