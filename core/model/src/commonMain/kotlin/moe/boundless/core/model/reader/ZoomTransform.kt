package moe.boundless.core.model.reader

/**
 * A uniform scale followed by a translation, the transform of a zoomed page: a content point `x` shows at `scale * x + t`.
 * Both renderers keep one per page and the shared rules below compute the next one, so the zoom buttons, the double tap and
 * the wide page auto zoom land on the same transform on every platform.
 */
public data class ZoomTransform(
    val scale: Double = 1.0,
    val translateX: Double = 0.0,
    val translateY: Double = 0.0,
) {
    /** Scales by [factor] about the viewport point ([px], [py]), the transform a pinch or a double tap makes. */
    public fun scaledAbout(
        factor: Double,
        px: Double,
        py: Double,
    ): ZoomTransform =
        ZoomTransform(
            scale = scale * factor,
            translateX = translateX * factor + px * (1 - factor),
            translateY = translateY * factor + py * (1 - factor),
        )

    /** The content point shown at viewport point ([px], [py]). */
    public fun contentPointAt(
        px: Double,
        py: Double,
    ): Pair<Double, Double> = Pair((px - translateX) / scale, (py - translateY) / scale)

    /** Whether the page is at rest: unzoomed and unpanned. */
    public val isIdentity: Boolean get() = this == Identity

    /** The values zoom works with. */
    public companion object {
        /** No zoom, no pan. */
        public val Identity: ZoomTransform = ZoomTransform()

        /** The biggest zoom a page allows. */
        public const val MAX_SCALE: Double = 4.0

        /** The smallest zoom unless Disable Zooming Out is on. */
        public const val MIN_SCALE: Double = 0.8

        /** Where a double tap zooms to. */
        public const val DOUBLE_TAP_SCALE: Double = 2.5

        /** Past this a double tap zooms out instead of in. */
        public const val DOUBLE_TAP_OUT_ABOVE: Double = 1.05

        /** One zoom button press multiplies or divides by this. */
        public const val BUTTON_FACTOR: Double = 1.5

        /** Past this a page counts as zoomed in, which locks the page swipe so a one finger drag pans. */
        public const val ZOOMED_IN_ABOVE: Double = 1.01

        /** The scale one zoom button press moves to from [scale], held to [minScale] to [MAX_SCALE]. Crossing 1x lands on 1x first. */
        public fun stepScale(
            scale: Double,
            zoomIn: Boolean,
            minScale: Double,
        ): Double {
            if (zoomIn) {
                val raw = scale * BUTTON_FACTOR
                return (if (scale < 0.999 && raw > 1) 1.0 else raw).coerceIn(minScale, MAX_SCALE)
            }
            val raw = scale / BUTTON_FACTOR
            return (if (scale > 1.001 && raw < 1) 1.0 else raw).coerceIn(minScale, MAX_SCALE)
        }

        /**
         * The transform one zoom button press leads to, zooming about the middle of the viewport. A page taller than the
         * screen by [overflow] stays covering it, and a page shrunk below 1x sits centred.
         */
        public fun stepTransform(
            current: ZoomTransform,
            viewportWidth: Double,
            viewportHeight: Double,
            zoomIn: Boolean,
            disableZoomOut: Boolean,
            overflow: Double = 0.0,
        ): ZoomTransform {
            val target = stepScale(current.scale, zoomIn, if (disableZoomOut) 1.0 else MIN_SCALE)
            if (kotlin.math.abs(target - current.scale) < 0.001) return current
            if (target < 1) {
                return ZoomTransform(target, viewportWidth * (1 - target) / 2, viewportHeight * (1 - target) / 2)
            }
            val ratio = target / current.scale
            val cx = viewportWidth / 2
            val cy = viewportHeight / 2
            val tx = (cx - ratio * (cx - current.translateX)).coerceIn(viewportWidth - viewportWidth * target, 0.0)
            val ty = (cy - ratio * (cy - current.translateY)).coerceIn(viewportHeight - (viewportHeight + overflow) * target, 0.0)
            return ZoomTransform(target, tx, ty)
        }

        /**
         * The transform a double tap at ([px], [py]) leads to. Zoomed in past [DOUBLE_TAP_OUT_ABOVE] it goes back to 1x,
         * keeping the spot of a tall page under the finger within its [overflow]. Otherwise it zooms to [DOUBLE_TAP_SCALE]
         * about the finger.
         */
        public fun doubleTap(
            current: ZoomTransform,
            px: Double,
            py: Double,
            overflow: Double = 0.0,
        ): ZoomTransform {
            if (current.scale > DOUBLE_TAP_OUT_ABOVE) {
                val (_, contentY) = current.contentPointAt(px, py)
                return ZoomTransform(1.0, 0.0, (py - contentY).coerceIn(-overflow, 0.0))
            }
            return current.scaledAbout(DOUBLE_TAP_SCALE, px, py)
        }

        /**
         * The wide page auto zoom: scales by [target] keeping the point at [anchorFraction] of the cell width (and the vertical
         * middle) where it was, so an edge anchor keeps that edge pinned while the far edge pans off screen.
         */
        public fun anchoredWideZoom(
            target: Double,
            anchorFraction: Double,
            cellWidth: Double,
            cellHeight: Double,
        ): ZoomTransform = ZoomTransform(target, -anchorFraction * cellWidth * (target - 1), -(cellHeight / 2) * (target - 1))

        /** Width over height past which a page counts as a scanned double spread. */
        public const val WIDE_PAGE_ASPECT: Double = 1.15

        /** The zoom of a wide page for its [aspect]: 1.4 to 2.2. */
        public fun wideZoomTarget(aspect: Double): Double = aspect.coerceIn(1.4, 2.2)

        /**
         * The horizontal anchor of the wide page zoom, 0 left to 1 right. Automatic takes the leading edge of the reading
         * direction: the right in a right to left layout and the left in every other.
         */
        public fun zoomAnchorFraction(
            position: ZoomStartPosition,
            mode: ComicReadingMode,
        ): Double =
            when (position) {
                ZoomStartPosition.Left -> 0.0
                ZoomStartPosition.Right -> 1.0
                ZoomStartPosition.Centre -> 0.5
                ZoomStartPosition.Automatic -> if (mode == ComicReadingMode.PagedRtl) 1.0 else 0.0
            }
    }
}
