// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.yauncher.data

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/** Built-in tiles that are not real apps. */
enum class InternalTile(val key: String) {
    SYSTEM_SETTINGS("internal:system_settings"),
    YAUNCHER_SETTINGS("internal:yauncher_settings"),
}

data class AppColors(val primary: Color, val secondary: Color, val accent: Color)

data class AppEntry(
    /** Stable key used for ordering / hiding. Package name for real apps. */
    val key: String,
    val label: String,
    val packageName: String?,
    val component: ComponentName?,
    val leanback: Boolean,
    val banner: ImageBitmap?,
    val icon: ImageBitmap?,
    val colors: AppColors,
    val internal: InternalTile? = null,
    val isSystemApp: Boolean = false,
)

class AppRepository(private val context: Context) {

    private val pm: PackageManager = context.packageManager

    /** Cache of decoded images, keyed by package + lastUpdateTime. */
    private val cache = HashMap<String, Triple<ImageBitmap?, ImageBitmap?, AppColors>>()

    suspend fun loadApps(): List<AppEntry> = withContext(Dispatchers.IO) {
        val self = context.packageName
        val byPackage = LinkedHashMap<String, Pair<ActivityInfo, Boolean>>()

        fun query(category: String, leanback: Boolean) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
            @Suppress("DEPRECATION")
            val list = pm.queryIntentActivities(intent, 0)
            for (ri in list) {
                val ai = ri.activityInfo ?: continue
                if (ai.packageName == self) continue
                // Prefer the leanback (TV) entry point if a package has both.
                if (!byPackage.containsKey(ai.packageName)) byPackage[ai.packageName] = ai to leanback
            }
        }
        query(Intent.CATEGORY_LEANBACK_LAUNCHER, true)
        query(Intent.CATEGORY_LAUNCHER, false)

        val apps = byPackage.values.mapNotNull { (ai, leanback) ->
            runCatching { buildEntry(ai, leanback) }.getOrNull()
        }

        apps + internalTiles()
    }

    private fun buildEntry(ai: ActivityInfo, leanback: Boolean): AppEntry {
        val pkg = ai.packageName
        @Suppress("DEPRECATION")
        val pi = pm.getPackageInfo(pkg, 0)
        val cacheKey = "$pkg@${pi.lastUpdateTime}"
        val (banner, icon, colors) = cache.getOrPut(cacheKey) {
            val bannerDrawable: Drawable? = ai.loadBanner(pm) ?: ai.applicationInfo.loadBanner(pm)
            val bannerBmp = bannerDrawable?.let { renderBanner(it) }
            val iconBmp = if (bannerBmp == null) renderIcon(ai.loadIcon(pm)) else null
            val colors = extractColors(bannerBmp ?: iconBmp)
            Triple(bannerBmp?.asImageBitmap(), iconBmp?.asImageBitmap(), colors)
        }
        val isSystem = (ai.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
        return AppEntry(
            key = pkg,
            label = ai.loadLabel(pm).toString().trim(),
            packageName = pkg,
            component = ComponentName(pkg, ai.name),
            leanback = leanback,
            banner = banner,
            icon = icon,
            colors = colors,
            isSystemApp = isSystem,
        )
    }

    private fun renderBanner(d: Drawable): Bitmap {
        // Banners are 16:9 (320x180dp). Render at intrinsic size but cap it so a
        // huge banner does not waste memory; the hero card shows it at ~400dp.
        val w0 = if (d.intrinsicWidth > 0) d.intrinsicWidth else 640
        val h0 = if (d.intrinsicHeight > 0) d.intrinsicHeight else 360
        val scale = minOf(1f, 960f / max(w0, 1))
        val w = (w0 * scale).roundToInt().coerceAtLeast(16)
        val h = (h0 * scale).roundToInt().coerceAtLeast(9)
        return d.toBitmap(w, h, Bitmap.Config.ARGB_8888)
    }

    private fun renderIcon(d: Drawable): Bitmap = d.toBitmap(192, 192, Bitmap.Config.ARGB_8888)

    private fun extractColors(bmp: Bitmap?): AppColors {
        if (bmp == null) return DEFAULT_COLORS
        val p = Palette.from(bmp).maximumColorCount(16).generate()
        val fallback = p.getDominantColor(0xFF2A2F45.toInt())
        val primary = p.getVibrantColor(p.getDominantColor(fallback))
        val secondary = p.getDarkVibrantColor(p.getDarkMutedColor(fallback))
        val accent = p.getLightVibrantColor(p.getMutedColor(primary))
        return AppColors(Color(primary), Color(secondary), Color(accent))
    }

    private fun internalTiles(): List<AppEntry> {
        val settingsLabel = context.getString(io.github.owbua.yauncher.R.string.tile_system_settings)
        val yauncherLabel = context.getString(io.github.owbua.yauncher.R.string.tile_yauncher_settings)
        return listOf(
            AppEntry(
                key = InternalTile.SYSTEM_SETTINGS.key, label = settingsLabel, packageName = null,
                component = null, leanback = true, banner = null, icon = null,
                colors = AppColors(Color(0xFF8E8E93), Color(0xFF3A3A3C), Color(0xFFD1D1D6)),
                internal = InternalTile.SYSTEM_SETTINGS,
            ),
            AppEntry(
                key = InternalTile.YAUNCHER_SETTINGS.key, label = yauncherLabel, packageName = null,
                component = null, leanback = true, banner = null, icon = null,
                colors = AppColors(Color(0xFF5E6AD2), Color(0xFF1C2140), Color(0xFF9AA5FF)),
                internal = InternalTile.YAUNCHER_SETTINGS,
            ),
        )
    }

    /** Builds the intent that starts [app]. */
    fun launchIntent(app: AppEntry): Intent? {
        val component = app.component ?: return null
        return Intent(Intent.ACTION_MAIN)
            .addCategory(if (app.leanback) Intent.CATEGORY_LEANBACK_LAUNCHER else Intent.CATEGORY_LAUNCHER)
            .setComponent(component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    }

    companion object {
        val DEFAULT_COLORS = AppColors(Color(0xFF3B4A8C), Color(0xFF1C2140), Color(0xFF7F8CFF))
    }
}

/** Applies the saved order (unknown apps are appended alphabetically) and filters hidden ones. */
fun arrange(apps: List<AppEntry>, order: List<String>, hidden: Set<String>): List<AppEntry> {
    val byKey = apps.associateBy { it.key }
    val known = order.mapNotNull { byKey[it] }
    val knownKeys = known.map { it.key }.toHashSet()
    val rest = apps.filter { it.key !in knownKeys }
        .sortedWith(compareBy<AppEntry>({ it.internal != null }, { it.label.lowercase() }))
    return (known + rest).filter { it.key !in hidden }
}
