package moe.boundless.core.model.design

/** Turns the user's choices and the platform's state into the one [ResolvedLook] the screens draw with. */
public object LookResolver {
    /**
     * Resolves [settings] against [env]. Pure: the same inputs give the same look, and the stored settings are never rewritten.
     *
     * - Dark: Light is light, Dark and AMOLED are dark, System follows the OS. A dark OS gives the Dark surface, never AMOLED.
     * - Accent: the stored id, with the old Nova name read as Nova. Wallpaper takes [LookEnvironment.systemAccentSeed] on Android
     *   and Mac and shows Default elsewhere or with no seed. An unknown id shows Default. Mono flips with the surface.
     * - Reduced: the user's Reduce Visual Effects, Low Power Mode or a critically hot device.
     * - Tier: never Flat. Android and Windows are Painted. Apple is Real when the OS has glass and Reduce Transparency is off, else
     *   Painted. Reduced effects (low power, heat, the user's setting) trim motion and the ambient wash, never the finish.
     * - Ambient: under glass and not reduced, and never on AMOLED, whose page stays black so the pixels are off.
     */
    public fun resolve(
        settings: AppearanceSettings,
        env: LookEnvironment,
    ): ResolvedLook {
        val dark =
            when (settings.mode) {
                AppearanceMode.Light -> false
                AppearanceMode.Dark, AppearanceMode.Amoled -> true
                AppearanceMode.System -> env.systemDark
            }
        val surface =
            when {
                !dark -> SurfaceTokens.Light
                settings.mode == AppearanceMode.Amoled -> SurfaceTokens.Amoled
                else -> SurfaceTokens.Dark
            }
        val reduced = settings.reduceVisualEffects || env.lowPower || env.thermalCritical
        val tier = tierFor(env)
        return ResolvedLook(
            surface = surface,
            accent = accentFor(settings.accentId, env).forSurface(dark),
            dark = dark,
            tier = tier,
            ambient = tier != GlassTier.Flat && !reduced && settings.mode != AppearanceMode.Amoled,
            uiFont = settings.uiFont,
            effectsReduced = reduced,
            highContrast = env.highContrast,
            coverFly = settings.coverFlyEnabled && !reduced,
            progressWeight = settings.progressWeight,
            progressStyle = settings.progressStyle,
            textScale = normalizeUiTextScale(settings.uiTextScale),
            compactTops = settings.compactTops,
        )
    }

    /** Glass is the only look: real where the OS draws it and Reduce Transparency is off, else painted. Never flat. */
    private fun tierFor(env: LookEnvironment): GlassTier =
        when {
            env.platform == LookPlatform.Android || env.platform == LookPlatform.Windows -> GlassTier.Painted
            env.supportsLiquidGlass && !env.reduceTransparency -> GlassTier.Real
            else -> GlassTier.Painted
        }

    private fun accentFor(
        accentId: String,
        env: LookEnvironment,
    ): AccentPalette {
        if (AccentPalettes.canonicalId(accentId) == AccentPalettes.WALLPAPER_ID) {
            val seed = env.systemAccentSeed
            return if (seed != null && env.platform.offersWallpaperAccent) {
                AccentPalettes.systemAccent(seed)
            } else {
                AccentPalettes.boundless
            }
        }
        return AccentPalettes.byId(accentId) ?: AccentPalettes.boundless
    }
}
