package moe.boundless.desktop.ui.shell

/** The ways the count of a tab rides its row, from the roomiest to the one that takes no room in the row. */
internal enum class BadgeFit {
    /** The whole pill: the digits with a comfortable padding. */
    Pill,

    /** The pill with a narrow padding. */
    Compact,

    /** A small dot, no digits. */
    Dot,

    /** On the corner of the icon, as on the rail: the row keeps all its room for the name. */
    Corner,
}

/** The test tags of the sidebar. */
internal object SidebarTags {
    /** The count in the row, named for the way it fits. */
    fun badge(fit: BadgeFit): String = "sidebar.badge.${fit.name}"

    /** The count on the corner of the icon. */
    const val CORNER = "sidebar.badge.corner"
}

/**
 * The numbers that decide how the count of a tab fits its row. The name of the tab keeps its width and the count takes what is left:
 * the whole pill, then a narrower one, then a dot, and when not even a dot fits it moves to the corner of the icon. Only a name that
 * does not fit by itself is ever cut. Pure and in dp, so a test pins the thresholds and the row reads the same numbers.
 */
internal object TabRowFit {
    /** The padding left and right of the digits in the whole pill and in the narrow one. */
    const val PILL_PAD_DP = 6f
    const val COMPACT_PAD_DP = 2f

    /** The height of the pill, and so the least it is wide: a single digit never makes it a narrow standing oval. */
    const val PILL_HEIGHT_DP = 18f

    /** The width and height of the dot. */
    const val DOT_DP = 8f

    /** The space between the icon, the name and the count in a row. */
    const val GAP_DP = 12f

    /** The width of the count when it is shown as [fit] with digits [textDp] wide. */
    fun width(
        fit: BadgeFit,
        textDp: Float,
    ): Float =
        when (fit) {
            BadgeFit.Pill -> maxOf(textDp + 2 * PILL_PAD_DP, PILL_HEIGHT_DP)
            BadgeFit.Compact -> maxOf(textDp + 2 * COMPACT_PAD_DP, PILL_HEIGHT_DP)
            BadgeFit.Dot -> DOT_DP
            BadgeFit.Corner -> 0f
        }

    /** The room a row of [rowDp] has for the name and the count, once the icon of [iconDp] and the space after it are taken. */
    fun room(
        rowDp: Float,
        iconDp: Float,
    ): Float = rowDp - iconDp - GAP_DP

    /**
     * The roomiest fit for a count with digits [textDp] wide that still leaves a name [labelDp] wide all of its [roomDp]; the corner
     * when none does. A name wider than [roomDp] by itself is cut whatever the fit, and then the count is on the corner.
     */
    fun pick(
        roomDp: Float,
        labelDp: Float,
        textDp: Float,
    ): BadgeFit =
        listOf(BadgeFit.Pill, BadgeFit.Compact, BadgeFit.Dot).firstOrNull { fit ->
            labelDp + GAP_DP + width(fit, textDp) <= roomDp
        } ?: BadgeFit.Corner
}
