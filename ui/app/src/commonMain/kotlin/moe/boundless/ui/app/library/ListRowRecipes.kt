package moe.boundless.ui.app.library

/** The numbers of a Library list row. Pure, so a test pins them. */
internal object ListRowRecipes {
    /** The cover width of the plain list and of the detailed list. */
    const val COVER_DP = 64
    const val DETAILED_COVER_DP = 96

    /** The padding above and below a row, and of a detailed row. */
    const val PADDING_DP = 8
    const val DETAILED_PADDING_DP = 12

    /** The line height of the title. */
    const val TITLE_LINE_SP = 21

    /** The gap after the cover. */
    const val COVER_GAP_DP = 14

    /** The gap after the selection check. */
    const val CHECK_GAP_DP = 10

    /** The title. */
    const val TITLE_SP = 16f

    /** The side of the progress ring of the plain list. */
    const val RING_DP = 32

    /** The size of the pin before a title. */
    const val PIN_DP = 12

    /** The cover width of the list for the detailed or the plain mode. */
    fun coverDp(detailed: Boolean): Int = if (detailed) DETAILED_COVER_DP else COVER_DP

    /** The padding above and below a row of the detailed or the plain mode. */
    fun paddingDp(detailed: Boolean): Int = if (detailed) DETAILED_PADDING_DP else PADDING_DP
}
