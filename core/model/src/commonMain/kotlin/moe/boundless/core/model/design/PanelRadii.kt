package moe.boundless.core.model.design

/**
 * Boundless's squarish radius scale in dp or points (the Flutter `PanelRadii`). Normal uses these as they are; Liquid Glass uses
 * [glassRadius] of each, with continuous corners where the platform has them.
 */
public object PanelRadii {
    /** Pills, tags, the segment thumb, badges. */
    public const val PILL: Double = 3.0

    /** Buttons, inputs, tabs, chapter rows. */
    public const val BUTTON: Double = 4.0

    /** Setting groups, notes, covers in Normal, the history card. */
    public const val TILE: Double = 6.0

    /** The panel card, sheets, the grid ground. */
    public const val CARD: Double = 8.0

    /** CTA blocks. */
    public const val BIG: Double = 10.0

    /** [PILL] in Liquid Glass. */
    public const val PILL_GLASS: Double = PILL * 3 + 8

    /** [BUTTON] in Liquid Glass. */
    public const val BUTTON_GLASS: Double = BUTTON * 3 + 8

    /** [TILE] in Liquid Glass. */
    public const val TILE_GLASS: Double = TILE * 3 + 8

    /** [CARD] in Liquid Glass. */
    public const val CARD_GLASS: Double = CARD * 3 + 8

    /** [BIG] in Liquid Glass. */
    public const val BIG_GLASS: Double = BIG * 3 + 8

    /** Poster covers in Liquid Glass, a fixed radius. */
    public const val COVER_GLASS: Double = 16.0

    /** The Liquid Glass radius of a Normal radius [flat]: `flat * 3 + 8`. */
    public fun glassRadius(flat: Double): Double = flat * 3 + 8
}
