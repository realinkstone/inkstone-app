package moe.boundless.core.model.design

import kotlin.math.max

/**
 * The accent palettes, copied hex for hex from the Flutter `AccentTheme` and the rules around them: which palette a surface
 * gets, the palette made from one seed color, and the ink that stays legible on a tint or a wash.
 */
public object AccentPalettes {
    /** Id of the palette a fresh install starts with. */
    public const val DEFAULT_ID: String = "boundless"

    /** Id of Mono, the one palette that flips with the surface. */
    public const val MONOCHROME_ID: String = "monochrome"

    /** Id of the Wallpaper palette, built from a system color where the platform has one. */
    public const val WALLPAPER_ID: String = "materialYou"

    /** Seeds under this HSL saturation are grays (macOS Graphite) and keep their gray. */
    public const val NEUTRAL_SATURATION: Double = 0.12

    /** The saturation floor of a palette made from a color that has a hue. */
    public const val MIN_SATURATION: Double = 0.4

    /** The least contrast the ink on an accent fill keeps with the middle of the fill: the WCAG floor for large text and icons. */
    public const val FILL_INK_CONTRAST: Double = 3.0

    private const val LIGHTNESS_MIN = 0.32
    private const val LIGHTNESS_MAX = 0.68
    private const val DARK_INK = 0x0B0B0F
    private const val OLD_NOVA_ID = "cosmicOrange"
    private const val OLD_BONE_ID = "void"
    private const val BONE_ID = "bone"
    private const val NOVA_ID = "nova"

    /** The near black ink Mono and high contrast fills use on a light fill. */
    public val darkInk: Int = Argb.opaque(DARK_INK)

    /** Default. */
    public val boundless: AccentPalette =
        palette(
            id = DEFAULT_ID,
            name = "Default",
            tint = 0x4B3AED,
            brand = intArrayOf(0x241D57, 0x4B3AED, 0x3D6FE0, 0x17AACB),
            accent = intArrayOf(0x4B3AED, 0x17AACB),
        )

    /** Nova, once called cosmicOrange. */
    public val nova: AccentPalette =
        palette(
            id = NOVA_ID,
            name = "Nova",
            tint = 0xE8732A,
            brand = intArrayOf(0x3A1808, 0xE8732A, 0xF2954A, 0xFFC66D),
            accent = intArrayOf(0xE8732A, 0xFFC66D),
        )

    /** Mono for a dark surface: white and silver with dark ink. A light surface takes [monochromeInk]. */
    public val monochrome: AccentPalette =
        palette(
            id = MONOCHROME_ID,
            name = "Mono",
            tint = 0xE6E6EB,
            brand = intArrayOf(0xFFFFFF, 0xE8E8ED, 0xC7C7CF, 0xA3A3AD),
            accent = intArrayOf(0xF4F4F7, 0xCFCFD7),
            onAccent = DARK_INK,
        )

    /** Mono for a light surface: black and graphite with white ink, so the accent always reads against the page. */
    public val monochromeInk: AccentPalette =
        palette(
            id = MONOCHROME_ID,
            name = "Mono",
            tint = 0x2A2A31,
            brand = intArrayOf(0x000000, 0x18181C, 0x383840, 0x5C5C66),
            accent = intArrayOf(0x0F0F13, 0x383840),
        )

    /** Reverse. */
    public val reverse: AccentPalette =
        palette(
            id = "reverse",
            name = "Reverse",
            tint = 0x5B4FE0,
            brand = intArrayOf(0x241D57, 0x5B4FE0, 0x9FB8E8, 0xF5F8FC),
            accent = intArrayOf(0x5B4FE0, 0x9FB8E8),
        )

    /** Blossom. */
    public val blossom: AccentPalette =
        palette(
            id = "blossom",
            name = "Blossom",
            tint = 0xE0447B,
            brand = intArrayOf(0x4A0E2E, 0xE0447B, 0xF2789F, 0xFFD6E8),
            accent = intArrayOf(0xE0447B, 0xFFD6E8),
        )

    /** Ember. */
    public val ember: AccentPalette =
        palette(
            id = "ember",
            name = "Ember",
            tint = 0xD62828,
            brand = intArrayOf(0x1A0800, 0xD62828, 0xFF6B1A, 0xFFC93F),
            accent = intArrayOf(0xD62828, 0xFFC93F),
        )

    /** Mint. */
    public val mint: AccentPalette =
        palette(
            id = "mint",
            name = "Mint",
            tint = 0x12A37E,
            brand = intArrayOf(0x052E26, 0x12A37E, 0x4DDBAB, 0xCFF7E7),
            accent = intArrayOf(0x12A37E, 0xCFF7E7),
        )

    /** Royal. */
    public val royal: AccentPalette =
        palette(
            id = "royal",
            name = "Royal",
            tint = 0x8A3FE8,
            brand = intArrayOf(0x1F0A33, 0x8A3FE8, 0xC08AF2, 0xF0C674),
            accent = intArrayOf(0x8A3FE8, 0xF0C674),
        )

    /** Bone, stored as "void" before 4.0.1 and read as bone. */
    public val bonePalette: AccentPalette =
        palette(
            id = BONE_ID,
            name = "Bone",
            tint = 0x5C5C66,
            brand = intArrayOf(0x000000, 0x18181C, 0x383840, 0x5C5C66),
            accent = intArrayOf(0x18181C, 0x383840),
        )

    /** The static gray placeholder of Wallpaper. The live one comes from [systemAccent]. */
    public val materialYou: AccentPalette =
        palette(
            id = WALLPAPER_ID,
            name = "Wallpaper",
            tint = 0x8E8E93,
            brand = intArrayOf(0x1C1C1E, 0x3A3A3C, 0x636366, 0x8E8E93),
            accent = intArrayOf(0x48484A, 0x8E8E93),
        )

    /** The nine fixed palettes in picker grid order. Wallpaper and per title palettes are never in it. */
    public val all: List<AccentPalette> =
        listOf(boundless, nova, monochrome, reverse, blossom, ember, mint, royal, bonePalette)

    /**
     * The Mint accent of a stored id as RGB, the seal red for the default or an unknown id: the one colour the Mint screens and the
     * widgets draw. Kept equal to ui:mint MintAccents by a test in ui:app.
     */
    public fun mintTint(id: String?): Int =
        when (canonicalId(id)) {
            "gold" -> 0xD9B25A
            NOVA_ID -> 0xD58A5E
            "ember" -> 0xE5714A
            "blossom" -> 0xE88AA6
            "royal" -> 0xAB8CF0
            "reverse" -> 0x8AA0F2
            "ink" -> 0x79C3E6
            "mint" -> 0x5FC49A
            "mono", "monochrome" -> 0xC3C7CC
            BONE_ID -> 0xECE7DB
            else -> MINT_SEAL
        }

    /** The default accent, Inkstone's seal red. */
    public const val MINT_SEAL: Int = 0xE0503F

    /** Accents only the Mint look draws (Sky); stored as they are, and the older looks fall back to the default for them. */
    public val MINT_ONLY_IDS: Set<String> = setOf("ink")

    /** The stored id [id] means now: the old cosmicOrange is nova, anything else is itself. */
    public fun canonicalId(id: String?): String? =
        when (id) {
            OLD_NOVA_ID -> NOVA_ID
            OLD_BONE_ID -> BONE_ID
            else -> id
        }

    /** The fixed palette stored under [id] (renames applied), or null for an unknown id, null and Wallpaper. */
    public fun byId(id: String?): AccentPalette? {
        val wanted = canonicalId(id) ?: return null
        return all.firstOrNull { it.id == wanted }
    }

    /** [palette] on a surface that is [dark] or not. Only Mono changes, so every other palette comes back as it is. */
    public fun forSurface(
        palette: AccentPalette,
        dark: Boolean,
    ): AccentPalette =
        when {
            palette.id != MONOCHROME_ID -> palette
            dark -> monochrome
            else -> monochromeInk
        }

    /**
     * A palette from one color, such as the average of a cover. The seed's lightness is clamped to 0.32 to 0.68 and its saturation
     * raised to [minSaturation], because real covers are often near black, near white or gray and an extreme seed would make a
     * muddy gradient. Brand is black toward the tint at 0.55, the tint, then the tint toward white at 0.3 and 0.6; accent is the
     * tint and the tint toward white at 0.45.
     */
    public fun fromSeed(
        seed: Int,
        id: String,
        displayName: String = "Cover",
        minSaturation: Double = MIN_SATURATION,
    ): AccentPalette {
        val hsl = Argb.toHsl(seed)
        val tint =
            Argb.fromHsl(
                hsl.copy(
                    saturation = max(hsl.saturation, minSaturation),
                    lightness = hsl.lightness.coerceIn(LIGHTNESS_MIN, LIGHTNESS_MAX),
                ),
            )
        val accent = listOf(tint, Argb.lerp(tint, Argb.WHITE, 0.45))
        return AccentPalette(
            id = id,
            displayName = displayName,
            tint = tint,
            brand =
                listOf(
                    Argb.lerp(Argb.BLACK, tint, 0.55),
                    tint,
                    Argb.lerp(tint, Argb.WHITE, 0.3),
                    Argb.lerp(tint, Argb.WHITE, 0.6),
                ),
            accent = accent,
            onAccent = inkOn(Argb.lerp(accent.first(), accent.last(), 0.5), Argb.WHITE),
        )
    }

    /** The Wallpaper palette for the system color [seed]. A gray seed keeps its gray. It keeps the stored Wallpaper id. */
    public fun systemAccent(seed: Int): AccentPalette {
        val neutral = Argb.toHsl(seed).saturation < NEUTRAL_SATURATION
        return fromSeed(
            seed = seed,
            id = WALLPAPER_ID,
            displayName = materialYou.displayName,
            minSaturation = if (neutral) 0.0 else MIN_SATURATION,
        )
    }

    /**
     * [tint] as small text ink on [surface]: pulled toward the surface's text in tenths until it reads at 4.5 against the
     * background (the Flutter `cinemaInk`), or the text itself when no tenth does. Raw tints fail 4.5 on most surfaces.
     */
    public fun accentInk(
        tint: Int,
        surface: SurfaceTokens,
    ): Int {
        for (i in 0 until INK_STEPS) {
            val candidate = Argb.lerp(tint, surface.text, i / INK_STEPS.toDouble())
            if (Argb.contrast(candidate, surface.background) >= Argb.TEXT_CONTRAST) return candidate
        }
        return surface.text
    }

    /**
     * The ink on a solid [fill]: the [designed] ink while it keeps [FILL_INK_CONTRAST] with the fill, else whichever of white and the
     * near black reads better.
     */
    public fun inkOn(
        fill: Int,
        designed: Int = Argb.WHITE,
    ): Int = if (Argb.contrast(designed, fill) >= FILL_INK_CONTRAST) designed else Argb.moreLegible(fill, Argb.WHITE, darkInk)

    /**
     * The ink for content on a translucent [wash] of [accent] at [alpha] over [over] (the page, or what the glass really sits on).
     * A wash lets the page through, so an opaque fill's `onAccent` can miss: Mono takes whichever of white and its dark ink reads
     * better on the blend, every other accent keeps white until white falls under [FILL_INK_CONTRAST] on the blend (a pale accent
     * over a light page) and then takes whichever reads better.
     */
    public fun inkOnWash(
        accent: AccentPalette,
        wash: Int,
        alpha: Double,
        over: Int,
    ): Int {
        val fill = Argb.blend(Argb.withAlpha(wash, alpha), over)
        if (accent.id == MONOCHROME_ID) return Argb.moreLegible(fill, Argb.WHITE, darkInk)
        return inkOn(fill, Argb.WHITE)
    }

    /**
     * How strongly a fill of [accent] washes glass. Mono on a dark surface is the flip of Void, silver with dark ink, so its wash
     * is nearly opaque where every other accent lets the glass show through. [painted] is the Android tier.
     */
    public fun glassFillStrength(
        accent: AccentPalette,
        painted: Boolean,
    ): Double =
        when {
            isLightMono(accent) -> if (painted) GlassRecipe.LIGHT_MONO_WASH_PAINTED else GlassRecipe.LIGHT_MONO_WASH_REAL
            else -> GlassRecipe.fillWash(painted)
        }

    /** The ink for content on a glass fill of [accent] over [over], see [inkOnWash]. */
    public fun glassFillInk(
        accent: AccentPalette,
        painted: Boolean,
        over: Int,
    ): Int = inkOnWash(accent, glassMid(accent), glassFillStrength(accent, painted), over)

    /**
     * The ink for content on an accent fill in the finish the app draws it in: [glassFillInk] on [glass], `onAccent` on a flat
     * fill, either one replaced by whichever of white and the near black reads better when it falls under [FILL_INK_CONTRAST] on
     * the middle of the fill. With [highContrast] (Increase Contrast or high contrast text) the ink is always whichever of the two
     * contrasts more with the fill's middle: the mean of the two accent stops when flat, the wash over [over] when glass.
     */
    public fun accentFillInk(
        accent: AccentPalette,
        glass: Boolean,
        painted: Boolean,
        over: Int,
        highContrast: Boolean = false,
    ): Int {
        if (!highContrast) return if (glass) glassFillInk(accent, painted, over) else inkOn(flatMiddle(accent), accent.onAccent)
        val middle =
            if (glass) {
                Argb.blend(Argb.withAlpha(glassMid(accent), glassFillStrength(accent, painted)), over)
            } else {
                flatMiddle(accent)
            }
        return Argb.moreLegible(middle, Argb.WHITE, darkInk)
    }

    private const val INK_STEPS = 10

    private fun flatMiddle(accent: AccentPalette): Int = Argb.lerp(accent.accent.first(), accent.accent.last(), 0.5)

    private fun isLightMono(accent: AccentPalette): Boolean = accent.id == MONOCHROME_ID && accent.onAccent != Argb.WHITE

    // The wash drops the near black first brand stop; the fill reads from the middle of what is left.
    private fun glassMid(accent: AccentPalette): Int {
        val stops = GlassRecipe.washStops(accent)
        return Argb.lerp(stops.first(), stops.last(), 0.5)
    }

    private fun palette(
        id: String,
        name: String,
        tint: Int,
        brand: IntArray,
        accent: IntArray,
        onAccent: Int? = null,
    ): AccentPalette =
        AccentPalette(
            id = id,
            displayName = name,
            tint = Argb.opaque(tint),
            brand = brand.map(Argb::opaque),
            accent = accent.map(Argb::opaque),
            onAccent = if (onAccent == null) Argb.WHITE else Argb.opaque(onAccent),
        )
}
