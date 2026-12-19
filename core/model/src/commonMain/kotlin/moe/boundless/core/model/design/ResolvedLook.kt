package moe.boundless.core.model.design

/**
 * The look the screens draw with, the only thing the UI layers see. Made by [LookResolver] from the user's
 * [AppearanceSettings] and the platform's [LookEnvironment].
 */
public data class ResolvedLook(
    /** The surface, text and border colors of the appearance in use. */
    public val surface: SurfaceTokens,
    /** The accent in use, already adjusted for the surface (Mono flips). */
    public val accent: AccentPalette,
    /** Whether the appearance is dark. True for dark and AMOLED, and for System on a dark OS. */
    public val dark: Boolean,
    /** How glass is drawn. [GlassTier.Flat] means Normal surfaces. */
    public val tier: GlassTier,
    /** Whether the ambient backdrop is drawn behind the screens. Only under glass, never while effects are reduced and never on AMOLED. */
    public val ambient: Boolean,
    /** The interface typeface. */
    public val uiFont: UiFont,
    /** Whether effects are held down: the user's Reduce Visual Effects, Low Power Mode or a critically hot device. */
    public val effectsReduced: Boolean,
    /** Whether the OS asked for more contrast, which switches ink on accent fills. */
    public val highContrast: Boolean,
    /** Whether a tapped cover flies into its page: the user's choice, and never while effects are reduced. */
    public val coverFly: Boolean = true,
    /** How heavy spinners and progress bars are drawn. */
    public val progressWeight: ProgressWeight = ProgressWeight.Regular,
    /** Plain lines or a moving wave. The wave holds still while effects are reduced. */
    public val progressStyle: ProgressStyle = ProgressStyle.Standard,
    /** How much larger or smaller the interface text is drawn: 0.85 to 1.30, 1 unchanged. */
    public val textScale: Double = TEXT_SCALE_DEFAULT,
    /** Whether the page heads at the top of the tabs are drawn small: the name in the bar, no giant word. */
    public val compactTops: Boolean = false,
) {
    /** Whether surfaces draw as glass, real or painted. */
    public val isGlass: Boolean get() = tier != GlassTier.Flat

    /** The look before anything is resolved, and for previews: dark, the Default accent, Normal surfaces. */
    public companion object {
        /** Dark, the Default accent, [GlassTier.Painted], with the ambient backdrop. */
        public val Default: ResolvedLook =
            ResolvedLook(
                surface = SurfaceTokens.Dark,
                accent = AccentPalettes.boundless,
                dark = true,
                tier = GlassTier.Painted,
                ambient = true,
                uiFont = UiFont.Default,
                effectsReduced = false,
                highContrast = false,
            )
    }
}
