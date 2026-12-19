package moe.boundless.kmp.ui.panel

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * The platform half of a painted shadow: the blurred rounded rectangle of [plan] in an 8 bit bitmap, black, for the tint to color.
 * The desktop app compiles the rest of the surface kit from this source and draws the same mask with Skia.
 */
internal fun shadowMask(plan: ShadowPlan): ImageBitmap {
    val bitmap = Bitmap.createBitmap(plan.bitmapWidth, plan.bitmapHeight, Bitmap.Config.ALPHA_8)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = android.graphics.Color.BLACK
    if (plan.sigma > PanelSurfaces.SKIA_MIN_SIGMA) {
        val radius = (plan.sigma - PanelSurfaces.SKIA_MIN_SIGMA) / PanelSurfaces.SKIA_SIGMA_PER_RADIUS
        paint.maskFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)
    }
    Canvas(bitmap).drawRoundRect(plan.rectLeft, plan.rectTop, plan.rectRight, plan.rectBottom, plan.corner, plan.corner, paint)
    return bitmap.asImageBitmap()
}
