// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher.home

import android.content.Context
import android.content.Intent
import android.util.Log
import io.github.owbua.flauncher.MainActivity

object HomeLauncher {
    const val TAG = "Flauncher"
    const val EXTRA_RESET = "io.github.owbua.flauncher.RESET"
    const val EXTRA_OPEN_SETTINGS = "io.github.owbua.flauncher.OPEN_SETTINGS"
    const val AMAZON_LAUNCHER = "com.amazon.tv.launcher"

    /** The intent that brings Flauncher to the front. [reset] = jump back to the first app. */
    @JvmStatic
    fun selfIntent(context: Context, reset: Boolean): Intent =
        Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(EXTRA_RESET, reset)

    fun launchSelf(context: Context, reset: Boolean): Boolean = try {
        context.startActivity(selfIntent(context, reset))
        true
    } catch (e: Exception) {
        Log.e(TAG, "Could not start Flauncher", e)
        false
    }

    /**
     * Opens the original Amazon home screen on purpose. Uses the redirect
     * service (same path as the long-press escape) so it is not bounced back.
     */
    fun openAmazonHome(context: Context): Boolean {
        if (HomeRedirectService.escapeToAmazonHome()) return true
        // Service off: nothing will redirect anyway, just start Amazon home.
        return try {
            context.startActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .setPackage(AMAZON_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        } catch (e: Exception) {
            Log.w(TAG, "Amazon launcher not available", e)
            false
        }
    }
}
