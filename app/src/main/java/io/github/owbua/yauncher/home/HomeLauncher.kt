// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.yauncher.home

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.util.Log
import io.github.owbua.yauncher.MainActivity

object HomeLauncher {
    const val TAG = "Yauncher"
    const val EXTRA_RESET = "io.github.owbua.yauncher.RESET"

    const val AMAZON_LAUNCHER = "com.amazon.tv.launcher"

    /** Brings Yauncher to the front. [reset] = jump back to the first app. */
    fun launchSelf(context: Context, reset: Boolean): Boolean {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(EXTRA_RESET, reset)
        return try {
            val opts = ActivityOptions.makeCustomAnimation(
                context, android.R.anim.fade_in, android.R.anim.fade_out
            )
            context.startActivity(intent, opts.toBundle())
            true
        } catch (e: Exception) {
            Log.e(TAG, "Could not start Yauncher", e)
            false
        }
    }

    /**
     * Opens the original Amazon home screen on purpose. The redirect service
     * leaves Amazon home alone until the user leaves it again.
     */
    fun openAmazonHome(context: Context): Boolean {
        HomeRedirectService.beginAmazonSession()
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .setPackage(AMAZON_LAUNCHER)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            HomeRedirectService.endAmazonSession()
            Log.w(TAG, "Amazon launcher not available", e)
            false
        }
    }
}
