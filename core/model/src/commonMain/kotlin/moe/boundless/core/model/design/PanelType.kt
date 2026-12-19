package moe.boundless.core.model.design

/**
 * The type scale sizes of the Flutter `PanelType`, in sp or points at the default content size, and the font names. The rows
 * that use them, with weight, line height and tracking, are [TextRole].
 */
public object PanelType {
    /** Eyebrow labels. */
    public const val CAPS: Double = 12.0

    /** Secondary lines. */
    public const val META: Double = 13.0

    /** Button labels. */
    public const val UI: Double = 15.0

    /** Body text. */
    public const val BODY: Double = 16.0

    /** Titles. */
    public const val TITLE: Double = 18.0

    /** Ledes. */
    public const val LEDE: Double = 20.0

    /** The Library title in Liquid Glass. */
    public const val H1: Double = 25.0

    /** The display number. */
    public const val SECTION: Double = 32.0

    /** Eyebrow tracking as a fraction of its size (the site's caps tracking), so 1.32 at [CAPS]. */
    public const val CAPS_TRACKING_EM: Double = 0.11

    /** [CAPS_TRACKING_EM] in sp or points at [CAPS]. */
    public const val CAPS_TRACKING: Double = CAPS_TRACKING_EM * CAPS

    /** The bundled UI face, in weights 400, 500, 600 and 700. `uiFont = system` swaps in the platform face. */
    public const val FONT_FAMILY: String = "Bricolage Grotesque"

    /** The only serif use: the optional section numeral. */
    public const val SERIF_FAMILY: String = "Georgia"

    /** The smallest badge size. A badge text runs 9 to 10.5. */
    public const val BADGE_SIZE_MIN: Double = 9.0

    /** The largest badge size, which is also [TextRole.Badge]. */
    public const val BADGE_SIZE_MAX: Double = 10.5

    /** The heaviest badge weight. A badge text runs 700 to 800. */
    public const val BADGE_WEIGHT_MAX: Int = 800

    /** The widest badge tracking in sp or points. A badge text runs 0 to 0.3. */
    public const val BADGE_TRACKING_MAX: Double = 0.3
}
