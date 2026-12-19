package moe.boundless.core.model.reader

import kotlin.math.round

/**
 * Page index to long strip scroll offset and back, from the learned page aspects (the Flutter `LongStripOffsets`). A page
 * whose aspect is not known yet takes the mean height of the known ones, or [unknownHeight] when given, so the strip lays out
 * at real proportions before its pictures decode and a page decoding above the viewport never pushes the one being read out of
 * view. Both renderers lay their rows out with this arithmetic. With [devicePixelRatio] each page height snaps to a whole
 * device pixel, as the strip draws it, so offsets match what is on screen. Units are whatever the caller measures in (points,
 * dp or pixels with a ratio of 1).
 */
public class StripGeometry(
    aspects: List<Double?>,
    public val columnWidth: Double,
    public val gap: Double,
    fallbackAspect: Double = DEFAULT_FALLBACK_ASPECT,
    unknownHeight: Double? = null,
    devicePixelRatio: Double? = null,
) {
    private val starts = DoubleArray(aspects.size + 1)

    /** How many pages the strip has. */
    public val pageCount: Int get() = starts.size - 1

    init {
        var knownHeight = 0.0
        var known = 0
        for (aspect in aspects) {
            if (aspect != null && aspect > 0) {
                knownHeight += columnWidth / aspect
                known++
            }
        }
        val missing = unknownHeight ?: if (known == 0) columnWidth / fallbackAspect else knownHeight / known
        for (i in aspects.indices) {
            val aspect = aspects[i]
            val height = if (aspect != null && aspect > 0) columnWidth / aspect else missing
            val placed = if (devicePixelRatio == null) height else snapToDevicePixel(height, devicePixelRatio)
            starts[i + 1] = starts[i] + placed + gap
        }
    }

    /** Top of [page] in the strip, clamped to the pages that exist. */
    public fun offsetForPage(page: Int): Double = if (pageCount == 0) 0.0 else starts[page.coerceIn(0, pageCount - 1)]

    /** The page whose box contains [offset]. */
    public fun pageForOffset(offset: Double): Int {
        if (pageCount == 0 || offset <= 0) return 0
        var low = 0
        var high = pageCount - 1
        while (low < high) {
            val mid = (low + high + 1) shr 1
            if (starts[mid] <= offset) low = mid else high = mid - 1
        }
        return low
    }

    /** The total height of the strip including the gap after the last page. */
    public val totalExtent: Double get() = starts[pageCount]

    /** The values the strip is laid out with. */
    public companion object {
        /**
         * How far a strip has scrolled, 0 to 1: [offset] over [extent], the most it can scroll (its content less its viewport).
         * A strip that does not scroll (an extent of 0 or less: a one page chapter, a short one) is at its end, 1, as the Flutter
         * reader treats it (`_detectNonScrollableChapter`), so the dock and the history read a chapter that fits as read.
         */
        public fun scrollFraction(
            offset: Double,
            extent: Double,
        ): Double = if (extent <= 0 || extent.isNaN()) 1.0 else (offset / extent).coerceIn(0.0, 1.0)

        /** The aspect (width over height) of a page when none is known: an ordinary comic page. */
        public const val DEFAULT_FALLBACK_ASPECT: Double = 0.7

        /** The placeholder height in points of a page whose header has not been read. */
        public const val PLACEHOLDER_HEIGHT: Double = 400.0

        /** [logical] rounded to a whole device pixel. A non finite size or a ratio that is not positive is returned unchanged. */
        public fun snapToDevicePixel(
            logical: Double,
            devicePixelRatio: Double,
        ): Double {
            if (!logical.isFinite() || !(devicePixelRatio > 0)) return logical
            return round(logical * devicePixelRatio) / devicePixelRatio
        }
    }
}
