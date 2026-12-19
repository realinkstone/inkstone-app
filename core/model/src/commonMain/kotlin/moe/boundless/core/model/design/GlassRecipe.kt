package moe.boundless.core.model.design

/** The five glass surfaces of the Flutter look, by the frost each blurs with. */
public enum class GlassKind(
    /** The backdrop blur in Flutter, which also sets the painted fill: more frost is more opaque. */
    public val frost: Double,
) {
    /** A card or group (frost 6). */
    Surface(6.0),

    /** A small tile (frost 4). */
    Tile(4.0),

    /** An accent fill such as a selected pill (frost 3). */
    Fill(3.0),

    /** A pane over busy content (frost 16). */
    Pane(16.0),

    /** A sheet (frost 18). */
    Sheet(18.0),
}

/**
 * The glass recipe of the Flutter look as numbers (`glass_surface.dart`), used where a platform can express it. Painted glass is
 * the Android tier: a fill and a rim, no blur. Apple draws real glass and uses the wash and tone numbers.
 */
public object GlassRecipe {
    /** The painted fill alpha at no frost. */
    public const val PAINTED_ALPHA_MIN: Double = 0.6

    /** The painted fill alpha at [PAINTED_FROST_FULL] frost and beyond. */
    public const val PAINTED_ALPHA_MAX: Double = 0.92

    /** The frost at which a painted fill is as opaque as it gets. */
    public const val PAINTED_FROST_FULL: Double = 16.0

    /** A wash with no accent: a quiet tint of the current accent. */
    public const val WASH_QUIET: Double = 0.10

    /** A [GlassKind.Surface] wash with an explicit accent. */
    public const val WASH_SURFACE_ACCENT: Double = 0.26

    /** A strong [GlassKind.Tile] wash. */
    public const val WASH_TILE_STRONG: Double = 0.30

    /** A [GlassKind.Fill] wash with an accent on painted glass. */
    public const val WASH_FILL_PAINTED: Double = 0.70

    /** A [GlassKind.Fill] wash with an accent on real glass. */
    public const val WASH_FILL_REAL: Double = 0.34

    /** A [GlassKind.Sheet] wash. */
    public const val WASH_SHEET: Double = 0.12

    /** A light Mono fill on real glass. */
    public const val LIGHT_MONO_WASH_REAL: Double = 0.88

    /** A light Mono fill on painted glass. */
    public const val LIGHT_MONO_WASH_PAINTED: Double = 0.94

    /** The pane tone on a dark surface: black at this alpha. */
    public const val PANE_TONE_DARK: Double = 0.38

    /** The pane tone on a light surface: white at this alpha. */
    public const val PANE_TONE_LIGHT: Double = 0.55

    /** The sheet tone on a dark surface: black at this alpha. */
    public const val SHEET_TONE_DARK: Double = 0.42

    /** The sheet tone on a light surface: white at this alpha. */
    public const val SHEET_TONE_LIGHT: Double = 0.50

    /** The rim stroke width; it is clipped to the inner half, so 1 shows. */
    public const val RIM_STROKE: Double = 2.0

    /** The width of the rim that shows. */
    public const val RIM_VISIBLE: Double = 1.0

    /** The alphas of the rim gradient of `glassInk`, top left to bottom right. */
    public val rimAlphas: List<Double> = listOf(0.28, 0.06, 0.14)

    /** The rim width of a selected control. */
    public const val SELECTION_RIM_WIDTH: Double = 0.5

    /** The alpha of the white rim of a selected control. */
    public const val SELECTION_RIM_ALPHA: Double = 0.22

    /** The alpha of the tint shadow of a selected control. */
    public const val SELECTION_SHADOW_ALPHA: Double = 0.3

    /** The blur of the tint shadow of a selected control. */
    public const val SELECTION_SHADOW_BLUR: Double = 12.0

    /** The vertical offset of the tint shadow of a selected control. */
    public const val SELECTION_SHADOW_DY: Double = 3.0

    /** The opacity of a painted fill with [frost]: 0.6 at none up to 0.92 at 16 and beyond. */
    public fun paintedAlpha(frost: Double): Double =
        PAINTED_ALPHA_MIN + (PAINTED_ALPHA_MAX - PAINTED_ALPHA_MIN) * (frost / PAINTED_FROST_FULL).coerceIn(0.0, 1.0)

    /** The painted fill of [kind] on [surface], at [visibility] (0 to 1) so a fade animates the color and not a layer. */
    public fun paintedFill(
        kind: GlassKind,
        surface: SurfaceTokens,
        visibility: Double = 1.0,
    ): Int = Argb.withAlpha(surface.surfaceSolid, paintedAlpha(kind.frost) * visibility)

    /**
     * How strongly [kind] washes with the accent. [branded] is an explicit accent on a surface, the strong tile, or an accent
     * fill; [painted] is the Android tier, which a fill needs denser. A light Mono fill is denser still, see
     * [AccentPalettes.glassFillStrength].
     */
    public fun washStrength(
        kind: GlassKind,
        branded: Boolean = false,
        painted: Boolean = false,
    ): Double =
        when (kind) {
            GlassKind.Surface -> if (branded) WASH_SURFACE_ACCENT else WASH_QUIET
            GlassKind.Tile -> if (branded) WASH_TILE_STRONG else WASH_QUIET
            GlassKind.Fill -> if (branded) fillWash(painted) else WASH_QUIET
            GlassKind.Pane -> WASH_QUIET
            GlassKind.Sheet -> WASH_SHEET
        }

    /** The wash of an accent [GlassKind.Fill]: 0.70 painted, 0.34 real. */
    public fun fillWash(painted: Boolean): Double = if (painted) WASH_FILL_PAINTED else WASH_FILL_REAL

    /** The brand stops a wash paints, top left to bottom right: the near black first stop is dropped. */
    public fun washStops(accent: AccentPalette): List<Int> = if (accent.brand.size > 2) accent.brand.drop(1) else accent.brand

    /** [washStops] at [strength]. */
    public fun washColors(
        accent: AccentPalette,
        strength: Double,
    ): List<Int> = washStops(accent).map { Argb.withAlpha(it, strength) }

    /** The tone layer over [kind], black on dark and white on light, or null for a kind with none. */
    public fun toneColor(
        kind: GlassKind,
        surface: SurfaceTokens,
    ): Int? =
        when (kind) {
            GlassKind.Pane -> tone(surface, PANE_TONE_DARK, PANE_TONE_LIGHT)
            GlassKind.Sheet -> tone(surface, SHEET_TONE_DARK, SHEET_TONE_LIGHT)
            else -> null
        }

    /** The rim gradient colors, top left to bottom right, scaled by [visibility]. */
    public fun rimColors(
        surface: SurfaceTokens,
        visibility: Double = 1.0,
    ): List<Int> = rimAlphas.map { surface.glassInk(it * visibility) }

    /** The gradient of a selected control in Liquid Glass: the tint to the last accent stop. */
    public fun selectionGradient(accent: AccentPalette): List<Int> = listOf(accent.tint, accent.accent.last())

    /** The white rim color of a selected control. */
    public fun selectionRim(): Int = Argb.withAlpha(Argb.WHITE, SELECTION_RIM_ALPHA)

    /** The tint shadow of a selected control. */
    public fun selectionShadow(accent: AccentPalette): ShadowSpec =
        ShadowSpec(
            color = Argb.withAlpha(accent.tint, SELECTION_SHADOW_ALPHA),
            dx = 0.0,
            dy = SELECTION_SHADOW_DY,
            blur = SELECTION_SHADOW_BLUR,
            spread = 0.0,
        )

    private fun tone(
        surface: SurfaceTokens,
        darkAlpha: Double,
        lightAlpha: Double,
    ): Int = if (surface.isDark) Argb.withAlpha(Argb.BLACK, darkAlpha) else Argb.withAlpha(Argb.WHITE, lightAlpha)
}
