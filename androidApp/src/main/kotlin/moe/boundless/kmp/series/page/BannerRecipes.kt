package moe.boundless.kmp.series.page

import kotlin.math.max
import kotlin.math.roundToInt

/** The numbers of the cover banner behind the Info page (the Flutter `SeriesCoverBanner`). Pure, so a test pins them. */
internal object BannerRecipes {
    /** Decode width in pixels of a banner that is not softened. Soft art needs no more. */
    const val DECODE_PX = 480

    /** The least a softened banner is decoded at: the blur is a small decode drawn stretched with a smooth filter. */
    const val MIN_DECODE_PX = 24

    /** A sigma under this draws the art crisp. */
    const val SOFT_SIGMA = 0.05

    /** How fast the decode shrinks as the blur grows. */
    private const val SHRINK_PER_SIGMA = 0.5

    /** Laid over the art so the text stays legible: black in Liquid Glass, the page's own ground in Normal. */
    const val SCRIM_GLASS = 0.28f
    const val SCRIM_FLAT = 0.45f

    /** Further than any banner reaches: a list scrolled past its first item has moved the banner away. */
    const val FAR_PX = 100_000f

    fun isSoft(sigma: Double): Boolean = sigma >= SOFT_SIGMA

    /** The width to decode the cover at for a blur of [sigma]. */
    fun decodeWidthPx(sigma: Double): Int =
        if (isSoft(sigma)) max(MIN_DECODE_PX, (DECODE_PX / (1 + sigma * SHRINK_PER_SIGMA)).roundToInt()) else DECODE_PX

    /** The height of a banner [widthPx] wide, for a range's height factor. */
    fun heightPx(
        widthPx: Float,
        heightFactor: Double,
    ): Float = widthPx * heightFactor.toFloat()

    /** How far a list has moved the banner up, from the list's first visible item and its offset. */
    fun scrolledPx(
        firstVisibleIndex: Int,
        firstVisibleOffsetPx: Int,
    ): Float = if (firstVisibleIndex > 0) FAR_PX else firstVisibleOffsetPx.toFloat()
}
