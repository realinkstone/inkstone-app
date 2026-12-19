package moe.boundless.core.model.design

/**
 * One accent: the colors a picked theme tints every gradient fill, ring and highlight with (the Flutter `AccentTheme`). All
 * colors are opaque ARGB. The loading ring gradient `spin` is not ported.
 */
public data class AccentPalette(
    /** Stored id, such as `boundless` or `materialYou`. */
    public val id: String,
    /** The name the picker shows. */
    public val displayName: String,
    /** One representative color, for a small dot or a plain text link. Not legible small text on its own, see [AccentPalettes.accentInk]. */
    public val tint: Int,
    /** The 4 stop gradient of the panel fill and hero wordmark. The first stop is near black and washes drop it. */
    public val brand: List<Int>,
    /** The 2 stop gradient of every button, pill and progress fill. */
    public val accent: List<Int>,
    /** Text and icons drawn on [accent] and [brand] fills. White except Mono on a dark surface. */
    public val onAccent: Int = Argb.WHITE,
) {
    /** This accent on a surface that is [dark] or not. Only Mono changes: silver on dark, graphite on light. */
    public fun forSurface(dark: Boolean): AccentPalette = AccentPalettes.forSurface(this, dark)
}
