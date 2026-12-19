package moe.boundless.kmp.search.screen

/** The numbers of the Search tab that are not in the shared kit (`search_screen.dart`, design 7.2). Pure, so a test pins them. */
internal object SearchRecipes {
    /** The padding round the field: start and end, over it, under it. */
    const val FIELD_SIDE_DP = 20
    const val FIELD_TOP_DP = 8
    const val FIELD_BOTTOM_DP = 4

    /** The padding over and under the text of the field. */
    const val FIELD_PADDING_Y_DP = 12

    /** The prefix search icon in Normal, and in the accent tint in Liquid Glass. */
    const val FIELD_ICON_DP = 20
    const val FIELD_ICON_GLASS_DP = 22

    /** The name on a source header: 15 bold. */
    const val HEADER_NAME_WEIGHT = 700

    /** The gap between the favicon and the name, and between the name and the count. */
    const val HEADER_ICON_GAP_DP = 8
    const val HEADER_COUNT_GAP_DP = 8

    /** The tallest the header is at rest, so it stays a touch target. */
    const val HEADER_MIN_HEIGHT_DP = 48

    /** The thumbnail of a library suggestion: its width and corner in Normal and in Liquid Glass. */
    const val THUMB_WIDTH_DP = 40
    const val THUMB_RADIUS_DP = 4
    const val THUMB_GLASS_RADIUS_DP = 10

    /** The line above results: text size, spinner side, and the glass card's padding across and down. */
    const val NOTICE_TEXT_SP = 12.5f
    const val NOTICE_MARK_DP = 15
    const val NOTICE_GLASS_PADDING_X_DP = 14
    const val NOTICE_GLASS_PADDING_Y_DP = 10

    /** The wait before any source answered: in Liquid Glass it floats on a card of this padding and text size. */
    const val SEARCHING_GLASS_PADDING_DP = 28
    const val SEARCHING_GLASS_TEXT_SP = 15.5f

    /** The prefix icon for the look in use. */
    fun fieldIconDp(liquidGlass: Boolean): Int = if (liquidGlass) FIELD_ICON_GLASS_DP else FIELD_ICON_DP

    /** The corner of a suggestion thumbnail for the look in use. */
    fun thumbRadiusDp(liquidGlass: Boolean): Int = if (liquidGlass) THUMB_GLASS_RADIUS_DP else THUMB_RADIUS_DP
}
