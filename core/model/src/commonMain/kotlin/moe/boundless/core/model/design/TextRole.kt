package moe.boundless.core.model.design

/** The surface or accent color a text role draws in. */
public enum class TextColor {
    /** Primary text of the surface. */
    Text,

    /** Secondary text of the surface. */
    TextMuted,

    /** Text on an accent fill. */
    OnAccent,

    /** The accent as small text ink, see [AccentPalettes.accentInk]. */
    AccentInk,

    /** The status or rating tone of a badge, see [StatusTones]. */
    Tone,
}

/** The Apple text style a role scales with under Dynamic Type, the `relativeTo` of `Font.custom`. */
public enum class AppleTextStyle(
    /** The SwiftUI `Font.TextStyle` case name. */
    public val styleName: String,
) {
    /** `largeTitle`. */
    LargeTitle("largeTitle"),

    /** `title2`. */
    Title2("title2"),

    /** `title3`. */
    Title3("title3"),

    /** `headline`. */
    Headline("headline"),

    /** `body`. */
    Body("body"),

    /** `subheadline`. */
    Subheadline("subheadline"),

    /** `footnote`. */
    Footnote("footnote"),

    /** `caption`. */
    Caption("caption"),

    /** `caption2`. */
    Caption2("caption2"),
}

/** The numbers of one text style. */
public data class TextSpec(
    /** Size in sp or points at the default content size. */
    public val size: Double,
    /** Weight, 400 to 800. */
    public val weight: Int,
    /** Line height as a multiple of [size]. */
    public val lineHeight: Double,
    /** Tracking as a fraction of [size]. */
    public val trackingEm: Double = 0.0,
) {
    /** Tracking in sp or points at [size]. */
    public val tracking: Double get() = trackingEm * size
}

private const val SUBTITLE_SIZE = 12.5

/**
 * The type table: every text role of the Flutter look with its numbers, color and Apple text style. Roles with a Liquid Glass
 * variant give it through [spec]. Sizes are at the default content size; Apple scales them with Dynamic Type through
 * [apple], Android through sp.
 */
public enum class TextRole(
    private val normal: TextSpec,
    private val glass: TextSpec,
    /** The color the role draws in. */
    public val color: TextColor,
    /** The Apple text style the role scales with. */
    public val apple: AppleTextStyle,
) {
    /** The display number. Georgia when it is the section numeral. */
    Section(TextSpec(PanelType.SECTION, 500, 1.15, -0.01), TextColor.Text, AppleTextStyle.LargeTitle),

    /** The Library title in Liquid Glass. */
    H1(TextSpec(PanelType.H1, 700, 1.25, -0.016), TextColor.Text, AppleTextStyle.Title2),

    /** A lede. */
    Lede(TextSpec(PanelType.LEDE, 700, 1.25), TextColor.Text, AppleTextStyle.Title3),

    /** A title. */
    Title(TextSpec(PanelType.TITLE, 700, 1.25), TextColor.Text, AppleTextStyle.Headline),

    /** Body text. */
    Body(TextSpec(PanelType.BODY, 400, 1.5), TextColor.TextMuted, AppleTextStyle.Body),

    /** A button label. */
    Ui(TextSpec(PanelType.UI, 700, 1.2), TextColor.OnAccent, AppleTextStyle.Subheadline),

    /** A settings row label: medium, tighter and with a 1.3 line in Liquid Glass. */
    RowLabel(
        TextSpec(PanelType.UI, 400, 1.5),
        TextSpec(PanelType.UI, 500, 1.3, -0.01),
        TextColor.Text,
        AppleTextStyle.Subheadline,
    ),

    /** A settings row subtitle, with a 1.35 line in Liquid Glass. */
    RowSubtitle(
        TextSpec(SUBTITLE_SIZE, 400, 1.5),
        TextSpec(SUBTITLE_SIZE, 400, 1.35),
        TextColor.TextMuted,
        AppleTextStyle.Caption,
    ),

    /** A secondary line. */
    Meta(TextSpec(PanelType.META, 400, 1.5), TextColor.TextMuted, AppleTextStyle.Footnote),

    /** An eyebrow label, tracked 0.11 em. */
    Caps(TextSpec(PanelType.CAPS, 700, 1.4, PanelType.CAPS_TRACKING_EM), TextColor.AccentInk, AppleTextStyle.Caption),

    /** A cover card title: bold and tracked -0.1 in Liquid Glass. */
    CardTitle(
        TextSpec(SUBTITLE_SIZE, 600, 1.25),
        TextSpec(SUBTITLE_SIZE, 700, 1.25, -0.008),
        TextColor.Text,
        AppleTextStyle.Caption,
    ),

    /** A cover card second line. */
    CardMeta(TextSpec(11.0, 400, 1.5), TextColor.TextMuted, AppleTextStyle.Caption2),

    /** A badge at its common values; sizes run [PanelType.BADGE_SIZE_MIN] to [PanelType.BADGE_SIZE_MAX], see [PanelType]. */
    Badge(TextSpec(PanelType.BADGE_SIZE_MAX, 700, 1.0), TextColor.Tone, AppleTextStyle.Caption2),
    ;

    constructor(spec: TextSpec, color: TextColor, apple: AppleTextStyle) : this(spec, spec, color, apple)

    /** The numbers of this role in Liquid Glass when [liquidGlass], else in Normal. */
    public fun spec(liquidGlass: Boolean): TextSpec = if (liquidGlass) glass else normal
}
