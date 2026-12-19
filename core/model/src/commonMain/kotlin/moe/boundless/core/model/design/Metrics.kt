package moe.boundless.core.model.design

/** Padding on four sides, in dp or points. */
public data class Insets(
    /** Start padding. */
    public val left: Double,
    /** Top padding. */
    public val top: Double,
    /** End padding. */
    public val right: Double,
    /** Bottom padding. */
    public val bottom: Double,
)

/** A horizontal and a vertical padding, in dp or points. */
public data class Padding2(
    /** Padding on the left and the right. */
    public val horizontal: Double,
    /** Padding on the top and the bottom. */
    public val vertical: Double,
)

/** Spacing and sizes of the Flutter look, in dp or points. Values that differ in Liquid Glass take a `liquidGlass` flag. */
public object Metrics {
    /** The gutter either side of a screen. */
    public const val SCREEN_GUTTER: Double = 20.0

    /** The padding around a tab header. */
    public val tabHeaderPadding: Insets = Insets(20.0, 12.0, 20.0, 4.0)

    /** The gap between sections. */
    public const val SECTION_GAP: Double = 22.0

    /** The smallest section gap. */
    public const val SECTION_GAP_MIN: Double = 12.0

    /** The largest section gap. */
    public const val SECTION_GAP_MAX: Double = 32.0

    /** Eyebrow to group. */
    public const val EYEBROW_GAP: Double = 10.0

    /** Padding of a card. */
    public const val PANEL_CARD_PADDING: Double = 20.0

    /** The side of a row icon mark: a 28 badge in Normal, a 30 mark in Liquid Glass. */
    public fun iconMark(liquidGlass: Boolean): Double = if (liquidGlass) 30.0 else 28.0

    /** The corner radius of a row icon mark: the button radius in Normal, 10 in Liquid Glass. */
    public fun iconMarkRadius(liquidGlass: Boolean): Double = if (liquidGlass) 10.0 else PanelRadii.BUTTON

    /** The glyph inside a row icon mark. */
    public const val ICON_GLYPH: Double = 16.0

    /** The gap between a row icon mark and the label: 12 in Normal, 13 in Liquid Glass. */
    public fun iconLabelGap(liquidGlass: Boolean): Double = if (liquidGlass) 13.0 else 12.0

    /** The padding of a settings row: 14 by 12 in Normal, 16 by 13 in Liquid Glass. */
    public fun settingsRowPadding(liquidGlass: Boolean): Padding2 = if (liquidGlass) Padding2(16.0, 13.0) else Padding2(14.0, 12.0)

    /** The width of a flat divider, in `border`. */
    public const val DIVIDER_FLAT: Double = 1.0

    /** The width of a divider on glass, in `glassInk(DIVIDER_GLASS_ALPHA)`, inset past the icon mark. */
    public const val DIVIDER_GLASS: Double = 0.5

    /** The alpha of the glass divider ink. */
    public const val DIVIDER_GLASS_ALPHA: Double = 0.10

    /** Gap between grid columns. */
    public const val GRID_GAP_ACROSS: Double = 12.0

    /** Gap between grid rows. */
    public const val GRID_GAP_DOWN: Double = 16.0

    /** Gap between grid rows when compact. */
    public const val GRID_GAP_DOWN_COMPACT: Double = 12.0

    /** The padding around a row of chips. */
    public val chipRowPadding: Insets = Insets(20.0, 0.0, 20.0, 10.0)

    /** The gap between chips. */
    public const val CHIP_GAP: Double = 8.0

    /** The padding inside a chip. */
    public val chipPadding: Padding2 = Padding2(14.0, 8.0)

    /** The padding inside a button. */
    public val buttonPadding: Padding2 = Padding2(20.0, 14.0)

    /** A cover's width over its height, 2:3. */
    public const val COVER_ASPECT: Double = 2.0 / 3.0

    /** The widest a readable column gets (`Dimens.readableMaxWidth`). */
    public const val READABLE_MAX_WIDTH: Double = 720.0
}
