package moe.boundless.kmp.shortcuts

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.IconCompat
import moe.boundless.kmp.R
import moe.boundless.kmp.settings.appearance.icon.AppIconVariant

/** The shortcut icons in the Mint look: the shortcut's glyph in the accent of the chosen app icon, on the icon's ground. */
internal object ShortcutIcons {
    private const val CANVAS = 432
    private const val GLYPH = 216

    fun render(
        context: Context,
        @DrawableRes glyph: Int,
        variant: AppIconVariant,
    ): IconCompat {
        val raster = glyphBitmap(context, glyph)
        val offset = (CANVAS - GLYPH) / 2f
        val icon = createBitmap(CANVAS, CANVAS)
        Canvas(icon).apply {
            drawColor(ContextCompat.getColor(context, R.color.ic_launcher_background))
            val ink = createBitmap(CANVAS, CANVAS)
            Canvas(ink).apply {
                drawBitmap(raster, offset, offset, Paint(Paint.FILTER_BITMAP_FLAG))
                drawColor(variant.tint, PorterDuff.Mode.SRC_IN)
            }
            drawBitmap(ink, 0f, 0f, null)
            ink.recycle()
        }
        raster.recycle()
        return IconCompat.createWithAdaptiveBitmap(icon)
    }

    private fun glyphBitmap(
        context: Context,
        @DrawableRes glyph: Int,
    ): Bitmap {
        val drawable = checkNotNull(AppCompatResources.getDrawable(context, glyph)) { "The shortcut glyph is missing." }
        val raster = createBitmap(GLYPH, GLYPH)
        drawable.setBounds(0, 0, GLYPH, GLYPH)
        drawable.draw(Canvas(raster))
        return raster
    }
}
