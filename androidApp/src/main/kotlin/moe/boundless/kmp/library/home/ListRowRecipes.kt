package moe.boundless.kmp.library.home

/** The numbers of a Library list row, which shares the History row recipe (design 7.1). Pure, so a test pins them. */
internal object ListRowRecipes {
    /** The cover width of the plain list and of the detailed list. */
    const val COVER_DP = 56
    const val DETAILED_COVER_DP = 80

    /** The gap between rows. */
    const val ROW_GAP_DP = 8

    /** The padding inside a row in Normal and in Liquid Glass. */
    const val PADDING_DP = 8
    const val PADDING_GLASS_DP = 10

    /** The gap after the cover in Normal and in Liquid Glass. */
    const val COVER_GAP_DP = 12
    const val COVER_GAP_GLASS_DP = 14

    /** The gap after the selection check. */
    const val CHECK_GAP_DP = 10

    /** The title: 15, and 16 bold tracked -0.2 in Liquid Glass. */
    const val TITLE_SP = 15f
    const val TITLE_GLASS_SP = 16f
    const val TITLE_GLASS_WEIGHT = 700
    const val TITLE_GLASS_TRACKING_SP = -0.2f

    /** The tint fill of a chosen row in Normal. */
    const val SELECTED_FILL_ALPHA = 0.12f

    /** The side of the progress ring of the plain list. */
    const val RING_DP = 32
    const val RING_STROKE_DP = 3

    /** The size of the pin before a title. */
    const val PIN_DP = 12

    /** The cover width of the list for the detailed or the plain mode. */
    fun coverDp(detailed: Boolean): Int = if (detailed) DETAILED_COVER_DP else COVER_DP

    /** The padding inside a row. */
    fun paddingDp(liquidGlass: Boolean): Int = if (liquidGlass) PADDING_GLASS_DP else PADDING_DP

    /** The gap after the cover. */
    fun coverGapDp(liquidGlass: Boolean): Int = if (liquidGlass) COVER_GAP_GLASS_DP else COVER_GAP_DP

    /** The size of the title. */
    fun titleSp(liquidGlass: Boolean): Float = if (liquidGlass) TITLE_GLASS_SP else TITLE_SP
}
