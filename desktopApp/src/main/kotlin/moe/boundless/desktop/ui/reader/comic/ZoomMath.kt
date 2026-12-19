package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.DoubleTapAnimationSpeed
import moe.boundless.core.model.reader.ZoomTransform

/**
 * The next transform of a long strip and how far its list must scroll to match. The strip is one scaled list: a vertical
 * position is the list's scroll and never a translation, so a pinch keeps the spot under the fingers by scrolling [scrollBy]
 * list pixels (positive is toward the end) while the matrix only holds the scale and the horizontal pan.
 */
internal data class StripZoom(
    val transform: ZoomTransform,
    val scrollBy: Double,
)

/**
 * The zoom arithmetic of the Android renderer over the shared [ZoomTransform], with no view in it. A viewport is [w] by [h] pixels,
 * and [overflow] is how much taller than the viewport a paged page is (a long page fitted to the width). Below 1x a page sits
 * centred; at 1x or more it keeps covering the viewport, so a pan never shows past an edge.
 */
internal object ZoomMath {
    private const val EDGE = 0.5

    /** [t] held to the scale limits, centred below 1x, with the horizontal pan held to the edges. A strip never translates vertically. */
    fun stripClamp(
        t: ZoomTransform,
        viewportWidth: Double,
        minScale: Double,
    ): ZoomTransform {
        val s = t.scale.coerceIn(minScale, ZoomTransform.MAX_SCALE)
        val tx =
            if (s < 1.0) {
                viewportWidth * (1 - s) / 2
            } else {
                t.translateX.coerceIn(viewportWidth - viewportWidth * s, 0.0)
            }
        return ZoomTransform(s, tx, 0.0)
    }

    /** A pinch, a double tap frame or a button: the strip at [target] scale about the viewport point ([fx], [fy]). */
    fun stripScaleAbout(
        current: ZoomTransform,
        target: Double,
        fx: Double,
        fy: Double,
        viewportWidth: Double,
        minScale: Double,
    ): StripZoom {
        val s = target.coerceIn(minScale, ZoomTransform.MAX_SCALE)
        val moved = current.scaledAbout(s / current.scale, fx, fy)
        val clamped = stripClamp(moved, viewportWidth, minScale)
        // The list pixel under the focus is screen y over scale (the matrix has no vertical translation), so keeping it fixed moves the list.
        return StripZoom(clamped, fy / current.scale - fy / clamped.scale)
    }

    /** A horizontal drag of [dx] pixels. */
    fun stripPan(
        current: ZoomTransform,
        dx: Double,
        viewportWidth: Double,
        minScale: Double,
    ): ZoomTransform = stripClamp(ZoomTransform(current.scale, current.translateX + dx, 0.0), viewportWidth, minScale)

    /** [t] held to the scale limits and, from 1x up, to the edges of a page [overflow] taller than the viewport. */
    fun pagedClamp(
        t: ZoomTransform,
        w: Double,
        h: Double,
        overflow: Double,
        minScale: Double,
    ): ZoomTransform {
        val s = t.scale.coerceIn(minScale, ZoomTransform.MAX_SCALE)
        if (s < 1.0) return ZoomTransform(s, w * (1 - s) / 2, h * (1 - s) / 2)
        val extra = overflow.coerceAtLeast(0.0)
        return ZoomTransform(
            scale = s,
            translateX = t.translateX.coerceIn(w - w * s, 0.0),
            translateY = t.translateY.coerceIn(h - (h + extra) * s, 0.0),
        )
    }

    /** A pinch or a double tap frame on a paged page: [target] scale about ([fx], [fy]). */
    fun pagedScaleAbout(
        current: ZoomTransform,
        target: Double,
        fx: Double,
        fy: Double,
        w: Double,
        h: Double,
        overflow: Double,
        minScale: Double,
    ): ZoomTransform {
        val s = target.coerceIn(minScale, ZoomTransform.MAX_SCALE)
        return pagedClamp(current.scaledAbout(s / current.scale, fx, fy), w, h, overflow, minScale)
    }

    /** A one finger drag of ([dx], [dy]) on a paged page. */
    fun pagedPan(
        current: ZoomTransform,
        dx: Double,
        dy: Double,
        w: Double,
        h: Double,
        overflow: Double,
        minScale: Double,
    ): ZoomTransform =
        pagedClamp(
            ZoomTransform(current.scale, current.translateX + dx, current.translateY + dy),
            w,
            h,
            overflow,
            minScale,
        )

    /**
     * Whether a paged page can still move sideways by [dx]. When it cannot, the drag belongs to the pager, which is the hand over of a
     * pan that has hit an edge to the swipe.
     */
    fun canPanX(
        t: ZoomTransform,
        w: Double,
        dx: Double,
    ): Boolean =
        when {
            t.scale <= 1.0 -> false
            dx > 0 -> t.translateX < -EDGE
            dx < 0 -> t.translateX > w - w * t.scale + EDGE
            else -> false
        }

    /** Whether a paged page can still move up or down by [dy]: a zoomed page, or a long one at 1x. */
    fun canPanY(
        t: ZoomTransform,
        h: Double,
        overflow: Double,
        dy: Double,
    ): Boolean {
        val lowest = h - (h + overflow.coerceAtLeast(0.0)) * t.scale
        return when {
            lowest >= -EDGE -> false
            dy > 0 -> t.translateY < -EDGE
            dy < 0 -> t.translateY > lowest + EDGE
            else -> false
        }
    }

    /** The point [fraction] of the way from [from] to [to], each part linearly like a matrix tween. */
    fun lerp(
        from: ZoomTransform,
        to: ZoomTransform,
        fraction: Double,
    ): ZoomTransform =
        ZoomTransform(
            scale = from.scale + (to.scale - from.scale) * fraction,
            translateX = from.translateX + (to.translateX - from.translateX) * fraction,
            translateY = from.translateY + (to.translateY - from.translateY) * fraction,
        )

    /**
     * The height the strip's list is measured at: the viewport over the smallest scale, so a strip zoomed out to the floor still fills
     * the screen. Paged lists are the viewport.
     */
    fun listHeight(
        viewportHeight: Int,
        minScale: Double,
        strip: Boolean,
    ): Int = if (strip) kotlin.math.ceil(viewportHeight / minOf(1.0, minScale)).toInt() else viewportHeight

    /**
     * The padding under the strip's list. The list is taller than what shows of it (the viewport over the current scale), and the
     * difference is padding it scrolls into, so the end of the content can always be brought up to the viewport's bottom edge: at
     * 1x with a floor of 0.8 it is a quarter of the viewport, zoomed out to the floor none, and zoomed in to 4x all but a quarter.
     */
    fun listPadding(
        viewportHeight: Int,
        minScale: Double,
        scale: Double,
        strip: Boolean,
    ): Int {
        if (!strip || viewportHeight <= 0) return 0
        val shown = (viewportHeight / scale).toInt()
        return (listHeight(viewportHeight, minScale, strip = true) - shown).coerceAtLeast(0)
    }

    /**
     * How long a zoom animation runs: the speed setting, and none when the system turns animations off or e-ink mode asks every
     * transition to be instant.
     */
    fun animationMillis(
        speed: DoubleTapAnimationSpeed,
        animationsOn: Boolean,
        eink: Boolean,
    ): Int = if (!animationsOn || eink) 0 else speed.millis
}
