package moe.boundless.desktop.ui.reader.comic

import kotlin.math.min

/**
 * The depth of a page turn in the pager: the page that is leaving (or coming back) slides over the next one, which moves only part of
 * the way and darkens a little until it is uncovered, and a soft shadow rides on the edge of the page on top. It is the cross slide
 * that the Mac pager's curl falls back to, and it is drawn from the position of the pager alone, so it follows a drag and a turn alike.
 */
internal object PageDepth {
    /** How much of its way the page underneath moves while the one on top slides across. */
    const val PARALLAX = 0.3f

    /** How dark the page underneath is when the page on top has only begun to leave. */
    const val DIM = 0.3f

    /** The width of the shadow on the edge of the page on top, in dp. */
    const val EDGE_DP = 28f

    /** The shadow's darkest alpha. */
    const val EDGE_ALPHA = 0.36f

    /** The share of a slide that is done, for a pager at [position]: 0 on a page, close to 1 just before the next. */
    fun share(position: Float): Float = position - kotlin.math.floor(position)

    /** The shift of the page underneath, in pixels along the axis of the slide. [share] is the part of the slide done. */
    fun underShift(
        extent: Float,
        share: Float,
        direction: Float,
    ): Float = (1f - share) * extent * direction * PARALLAX

    /** The shift of the page on top: it keeps the pace of the pager. */
    fun topShift(
        extent: Float,
        share: Float,
        direction: Float,
    ): Float = -share * extent * direction

    /** How dark the page underneath is, 0 once it is uncovered. */
    fun dimAlpha(share: Float): Float = DIM * (1f - share.coerceIn(0f, 1f))

    /** How dark the shadow on the edge is: nothing at either end of the slide, so a page at rest shows none. */
    fun edgeAlpha(share: Float): Float {
        val s = share.coerceIn(0f, 1f)
        return EDGE_ALPHA * min(1f, EDGE_RAMP * min(s, 1f - s))
    }

    private const val EDGE_RAMP = 6f
}
