package moe.boundless.core.model.design

/** One drop shadow, in dp or points. [spread] is negative to pull the shadow in under the card. */
public data class ShadowSpec(
    /** Shadow color, ARGB. */
    public val color: Int,
    /** Horizontal offset. */
    public val dx: Double,
    /** Vertical offset. */
    public val dy: Double,
    /** Blur radius. */
    public val blur: Double,
    /** Spread; negative shrinks the shadow. */
    public val spread: Double,
)

/**
 * The surface, text and border colors of one appearance (the Flutter `PanelTokens`): [background] is the page, [surfaceSolid] a
 * card on it. All ARGB. The three appearances are [Dark], [Amoled] and [Light].
 */
public data class SurfaceTokens(
    /** The page. */
    public val background: Int,
    /** A card, sheet or other solid surface on the page. */
    public val surfaceSolid: Int,
    /** Primary text. */
    public val text: Int,
    /** Secondary text. */
    public val textMuted: Int,
    /** A hairline. Decorative, never the only cue to a control. */
    public val border: Int,
    /** A stronger hairline. */
    public val borderStrong: Int,
) {
    /** Whether this is a dark appearance: the text is lighter than the page. */
    public val isDark: Boolean = Argb.luminance(text) > Argb.luminance(background)

    /** The 1 line highlight inside a card's top edge: white at 8% on dark, 70% on light. */
    public val rim: Int = Argb.withAlpha(Argb.WHITE, if (isDark) RIM_ALPHA_DARK else RIM_ALPHA_LIGHT)

    /** The card shadow: black at 75% on dark, 14163C at 28% on light, offset (0, 10), blur 26, spread -16. */
    public val cardShadow: ShadowSpec =
        ShadowSpec(
            color =
                if (isDark) {
                    Argb.withAlpha(Argb.BLACK, SHADOW_ALPHA_DARK)
                } else {
                    Argb.withAlpha(Argb.opaque(SHADOW_LIGHT_RGB), SHADOW_ALPHA_LIGHT)
                },
            dx = 0.0,
            dy = 10.0,
            blur = 26.0,
            spread = -16.0,
        )

    /** Fill and hairline ink for content drawn on glass: white at [alpha] on dark, black on light. */
    public fun glassInk(alpha: Double): Int = Argb.withAlpha(if (isDark) Argb.WHITE else Argb.BLACK, alpha)

    /** The appearances. */
    public companion object {
        private const val RIM_ALPHA_DARK = 0.08
        private const val RIM_ALPHA_LIGHT = 0.7
        private const val SHADOW_ALPHA_DARK = 0.75
        private const val SHADOW_ALPHA_LIGHT = 0.28
        private const val SHADOW_LIGHT_RGB = 0x14163C

        /** Dark. */
        public val Dark: SurfaceTokens =
            SurfaceTokens(
                background = Argb.opaque(0x0A0B11),
                surfaceSolid = Argb.opaque(0x14161F),
                text = Argb.opaque(0xE9EBF5),
                textMuted = Argb.opaque(0x868DA5),
                border = 0x17FFFFFF,
                borderStrong = 0x29FFFFFF,
            )

        /** AMOLED: a black page, so the pixels switch off. */
        public val Amoled: SurfaceTokens =
            SurfaceTokens(
                background = Argb.opaque(0x000000),
                surfaceSolid = Argb.opaque(0x0D0F18),
                text = Argb.opaque(0xE9EBF5),
                textMuted = Argb.opaque(0x868DA5),
                border = 0x17FFFFFF,
                borderStrong = 0x29FFFFFF,
            )

        /** Light: a soft violet tinted white page. */
        public val Light: SurfaceTokens =
            SurfaceTokens(
                background = Argb.opaque(0xF3F3FA),
                surfaceSolid = Argb.opaque(0xFFFFFF),
                text = Argb.opaque(0x14161F),
                textMuted = Argb.opaque(0x5B5F72),
                border = 0x21241D57,
                borderStrong = 0x38241D57,
            )
    }
}
