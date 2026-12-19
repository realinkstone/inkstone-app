package moe.boundless.kmp.reader.comic

import android.content.Context
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.Build
import android.view.View
import moe.boundless.core.model.reader.TintBlendMode

/**
 * The dimmer over the pages: a tint, composited with the mode the setting names. It is a view in the same stack as the pages so a
 * blend mode mixes with the pictures under it, which a layer drawn above the whole stack could not do. It takes no touch.
 */
internal class DimmerView(
    context: Context,
) : View(context) {
    private val paint = Paint()

    init {
        visibility = GONE
    }

    /** Shows [plan], or hides the dimmer for null. */
    fun show(plan: DimmerPlan?) {
        if (plan == null) {
            visibility = GONE
            return
        }
        paint.color = plan.argb
        applyBlend(plan.blend)
        visibility = VISIBLE
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }

    private fun applyBlend(mode: TintBlendMode) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            paint.blendMode =
                when (mode) {
                    TintBlendMode.Normal -> BlendMode.SRC_OVER
                    TintBlendMode.Multiply -> BlendMode.MULTIPLY
                    TintBlendMode.Screen -> BlendMode.SCREEN
                    TintBlendMode.Overlay -> BlendMode.OVERLAY
                    TintBlendMode.Difference -> BlendMode.DIFFERENCE
                    TintBlendMode.Saturation -> BlendMode.SATURATION
                }
        } else {
            // Before Android 10 only these four blend; Difference and Saturation draw as a plain tint.
            paint.xfermode =
                when (mode) {
                    TintBlendMode.Multiply -> PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
                    TintBlendMode.Screen -> PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                    TintBlendMode.Overlay -> PorterDuffXfermode(PorterDuff.Mode.OVERLAY)
                    else -> null
                }
        }
    }
}

/**
 * The e-ink flash: a full screen wash that fades in, is held, and fades out, to clear ghosting. It is white unless the reader chose
 * black, never a theme colour, because it has to be stark.
 */
internal class FlashView(
    context: Context,
) : View(context) {
    init {
        alpha = 0f
        visibility = GONE
    }

    private var pendingFade: Runnable? = null

    /** Runs one flash. A flash already in progress starts again. */
    fun flash(plan: FlashPlan) {
        animate().cancel()
        pendingFade?.let { removeCallbacks(it) }
        setBackgroundColor(plan.argb)
        visibility = VISIBLE
        animate()
            .alpha(1f)
            .setDuration(plan.fadeMillis.toLong())
            .withEndAction {
                val fade = Runnable { fadeOut(plan.fadeMillis) }
                pendingFade = fade
                postDelayed(fade, (plan.holdMillis - plan.fadeMillis).coerceAtLeast(0).toLong())
            }.start()
    }

    private fun fadeOut(fadeMillis: Int) {
        animate()
            .alpha(0f)
            .setDuration(fadeMillis.toLong())
            .withEndAction { visibility = GONE }
            .start()
    }

    override fun onDetachedFromWindow() {
        animate().cancel()
        pendingFade?.let { removeCallbacks(it) }
        super.onDetachedFromWindow()
    }
}
