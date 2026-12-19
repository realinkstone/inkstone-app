package moe.boundless.ui.app.library

import moe.boundless.core.model.library.ContinueRailStyle

/** The numbers of the Continue shelf. Pure, so a test pins them. */
internal object ShelfRecipes {
    /** The gutter either side of the shelf. */
    const val INSET_DP = 18

    /** The gap between two cards. */
    const val CARD_GAP_DP = 12

    /** The gap between the section title and the cards. */
    const val HEADER_GAP_DP = 8

    /** The card is this share of the width between the gutters, within the two limits below. */
    const val WIDTH_FRACTION = 0.86

    /** The narrowest and the widest a card is. */
    const val MIN_WIDTH_DP = 248.0
    const val MAX_WIDTH_DP = 316.0

    /** The cover inside the card. */
    const val COVER_WIDTH_DP = 64
    const val COVER_HEIGHT_DP = 96

    /** The padding inside the card and the gap after the cover. */
    const val PADDING_DP = 10
    const val COVER_GAP_DP = 12

    /** The title: 14.5 bold, tracked -0.2, line 1.22. */
    const val TITLE_SP = 14.5f
    const val TITLE_TRACKING_SP = -0.2f
    const val TITLE_LINE_HEIGHT = 1.22f
    const val TITLE_WEIGHT = 700

    /** The percent beside the bar: 11.5 bold. */
    const val PERCENT_SP = 11.5f
    const val PERCENT_WEIGHT = 700

    /** The gap between the bar and the percent, and after the percent. */
    const val PERCENT_GAP_DP = 8
    const val RESUME_GAP_DP = 10

    /** The resume mark: a square this wide. */
    const val RESUME_DP = 30

    /** The numbers of one rail style: the gap between tiles, and the cover (which is also the width of a Covers or Compact tile). */
    data class RailMetrics(
        val gapDp: Int,
        val coverWidthDp: Int,
        val coverHeightDp: Int,
    )

    /** From this window width on the Covers style takes its larger tile. */
    const val WIDE_WINDOW_DP = 600.0

    /** The Covers and Compact tiles (the Flutter `_metricsFor`); the Cards style is sized by [cardWidthDp]. */
    fun railMetrics(
        style: ContinueRailStyle,
        windowDp: Double,
    ): RailMetrics =
        when (style) {
            ContinueRailStyle.Cards -> {
                RailMetrics(CARD_GAP_DP, COVER_WIDTH_DP, COVER_HEIGHT_DP)
            }

            ContinueRailStyle.Covers -> {
                if (windowDp >=
                    WIDE_WINDOW_DP
                ) {
                    RailMetrics(COVERS_GAP_DP, COVERS_WIDE_WIDTH_DP, COVERS_WIDE_HEIGHT_DP)
                } else {
                    RailMetrics(COVERS_GAP_DP, COVERS_WIDTH_DP, COVERS_HEIGHT_DP)
                }
            }

            ContinueRailStyle.Compact -> {
                RailMetrics(COMPACT_GAP_DP, COMPACT_WIDTH_DP, COMPACT_HEIGHT_DP)
            }
        }

    const val COVERS_GAP_DP = 14
    const val COVERS_WIDTH_DP = 104
    const val COVERS_HEIGHT_DP = 156
    const val COVERS_WIDE_WIDTH_DP = 120
    const val COVERS_WIDE_HEIGHT_DP = 180
    const val COMPACT_GAP_DP = 10
    const val COMPACT_WIDTH_DP = 72
    const val COMPACT_HEIGHT_DP = 100

    /** The width of a card in a window [windowDp] wide. */
    fun cardWidthDp(windowDp: Double): Double = ((windowDp - 2 * INSET_DP) * WIDTH_FRACTION).coerceIn(MIN_WIDTH_DP, MAX_WIDTH_DP)

    /** The whole percent of a progress in permille, clamped to 0 up to 100. */
    fun percent(permille: Int): Int = (permille.coerceIn(0, FULL_PERMILLE) + HALF_PERCENT_PERMILLE) / PERMILLE_PER_PERCENT

    /** The fill of the bar from the progress in permille. */
    fun fraction(permille: Int): Float = permille.coerceIn(0, FULL_PERMILLE) / FULL_PERMILLE.toFloat()

    private const val FULL_PERMILLE = 1000
    private const val PERMILLE_PER_PERCENT = 10
    private const val HALF_PERCENT_PERMILLE = 5
}
