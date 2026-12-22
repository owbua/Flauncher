// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.owbua.flauncher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import io.github.owbua.flauncher.R
import kotlin.math.max

/**
 * Pre-renders everything that would otherwise cost GPU time on every frame.
 *
 * Fire TV sticks have weak GPUs. Rounded-corner clipping, gradients and
 * scaling large banners each frame add up, so tiles are baked once into
 * small bitmaps with the rounded corners, the glass rim and the fallback
 * artwork already in them. At runtime a tile is a single bitmap draw.
 */
object TileArt {
    /** Tile bitmap size: a bit larger than a focused tile on a 1080p screen. */
    const val W = 448
    const val H = 252
    private const val RADIUS = W * 0.082f

    private val aa = Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG

    fun fromBanner(banner: Bitmap): ImageBitmap = bake { c, rect, paint ->
        // centre-crop the banner into the rounded tile
        val scale = max(W / banner.width.toFloat(), H / banner.height.toFloat())
        val m = Matrix().apply {
            setScale(scale, scale)
            postTranslate((W - banner.width * scale) / 2f, (H - banner.height * scale) / 2f)
        }
        paint.shader = BitmapShader(banner, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(m) }
        c.drawRoundRect(rect, RADIUS, RADIUS, paint)
    }

    fun fromIcon(icon: Drawable, colors: AppColors): ImageBitmap = bake { c, rect, paint ->
        paint.shader = LinearGradient(0f, 0f, W.toFloat(), H.toFloat(),
            colors.primary.toArgb(), colors.secondary.toArgb(), Shader.TileMode.CLAMP)
        c.drawRoundRect(rect, RADIUS, RADIUS, paint)
        val s = (H * 0.52f).toInt()
        icon.setBounds((W - s) / 2, (H - s) / 2, (W + s) / 2, (H + s) / 2)
        icon.draw(c)
    }

    fun internal(ctx: Context, tile: InternalTile, colors: AppColors): ImageBitmap = bake { c, rect, paint ->
        paint.shader = LinearGradient(0f, 0f, W.toFloat(), H.toFloat(),
            intArrayOf(colors.accent.toArgb(), colors.primary.toArgb(), colors.secondary.toArgb()),
            null, Shader.TileMode.CLAMP)
        c.drawRoundRect(rect, RADIUS, RADIUS, paint)
        val (res, frac) = when (tile) {
            InternalTile.SYSTEM_SETTINGS -> R.drawable.ic_gear to 0.56f
            InternalTile.FLAUNCHER_SETTINGS -> R.drawable.ic_launcher_foreground to 0.95f
        }
        ctx.getDrawable(res)?.let { d ->
            val s = (H * frac).toInt()
            d.setBounds((W - s) / 2, (H - s) / 2, (W + s) / 2, (H + s) / 2)
            d.draw(c)
        }
    }

    /**
     * A folder: a frosted panel, tinted by its first app, with up to nine of
     * its tiles in a 3 × 3 grid, filled row by row like on tvOS.
     */
    fun folder(tiles: List<ImageBitmap>, tint: Color): ImageBitmap = bake { c, rect, paint ->
        val top = lerp(Color(0xFF4A4C55), tint, 0.16f)
        val bottom = lerp(Color(0xFF24252B), tint, 0.10f)
        paint.shader = LinearGradient(0f, 0f, 0f, H.toFloat(), top.toArgb(), bottom.toArgb(), Shader.TileMode.CLAMP)
        c.drawRoundRect(rect, RADIUS, RADIUS, paint)
        paint.shader = null
        val miniW = 108f
        val miniH = miniW * 9f / 16f
        val gapX = 14f
        val gapY = 11f
        val left = (W - (miniW * 3 + gapX * 2)) / 2f
        val topY = (H - (miniH * 3 + gapY * 2)) / 2f
        val dst = RectF()
        tiles.take(FOLDER_PREVIEW).forEachIndexed { i, t ->
            val x = left + (i % 3) * (miniW + gapX)
            val y = topY + (i / 3) * (miniH + gapY)
            dst.set(x, y, x + miniW, y + miniH)
            c.drawBitmap(t.asAndroidBitmap(), null, dst, paint)
        }
    }

    const val FOLDER_PREVIEW = 9

    private inline fun bake(draw: (Canvas, RectF, Paint) -> Unit): ImageBitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val rect = RectF(0f, 0f, W.toFloat(), H.toFloat())
        val paint = Paint(aa)
        draw(c, rect, paint)
        // Glass rim: faint light at the top edge, faint shade at the bottom.
        val rim = Paint(aa).apply {
            shader = LinearGradient(0f, 0f, 0f, H.toFloat(),
                intArrayOf(0x22FFFFFF, 0x00FFFFFF, 0x00000000, 0x30000000),
                floatArrayOf(0f, 0.06f, 0.9f, 1f), Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(rect, RADIUS, RADIUS, rim)
        return bmp.asImageBitmap()
    }

    // --- background ----------------------------------------------------------

    private const val BG_W = 320
    private const val BG_H = 180
    private val bgCache = object : LinkedHashMap<AppColors, ImageBitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<AppColors, ImageBitmap>?) = size > 12
    }

    /**
     * The soft colour field behind the home screen, rendered once at low
     * resolution (it is all gradients, so upscaling is invisible) and then
     * drawn as one bitmap per frame instead of three full-screen shaders.
     */
    fun background(colors: AppColors): ImageBitmap = synchronized(bgCache) {
        bgCache.getOrPut(colors) { renderBackground(colors) }
    }

    private fun renderBackground(colors: AppColors): ImageBitmap {
        val bmp = Bitmap.createBitmap(BG_W, BG_H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val w = BG_W.toFloat()
        val h = BG_H.toFloat()
        c.drawColor(0xFF07080C.toInt())
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        fun blob(color: Color, cx: Float, cy: Float, r: Float, a: Float) {
            val col = muted(color)
            p.shader = RadialGradient(cx, cy, r,
                intArrayOf(col.copy(alpha = a).toArgb(), col.copy(alpha = a * 0.35f).toArgb(), 0),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
        }
        val r = max(w, h)
        blob(colors.secondary, w * 0.18f, h * 0.16f, r * 0.80f, 1f)
        blob(colors.primary, w * 0.82f, h * 0.20f, r * 0.62f, 0.95f)
        blob(colors.accent, w * 0.46f, h * 0.64f, r * 0.48f, 0.55f)
        p.shader = LinearGradient(0f, 0f, 0f, h,
            intArrayOf(0x00000000, 0x26000000, 0xA6000000.toInt()), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        return bmp.asImageBitmap()
    }

    private fun muted(c: Color): Color = lerp(c, Color(0xFF0B0D12), 0.22f)
}
