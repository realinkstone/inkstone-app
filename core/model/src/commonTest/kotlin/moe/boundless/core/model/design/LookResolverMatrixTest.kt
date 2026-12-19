package moe.boundless.core.model.design

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The resolver against a table: named special cases with literal answers, then every combination of the inputs. */
class LookResolverMatrixTest {
    private val seed = 0xFF3F6FE0.toInt()
    private val dark = SurfaceTokens.Dark
    private val light = SurfaceTokens.Light
    private val amoled = SurfaceTokens.Amoled

    private fun settings(
        mode: AppearanceMode = AppearanceMode.Dark,
        finish: ChromeFinish = ChromeFinish.Flat,
        accentId: String = "boundless",
        reduceVisualEffects: Boolean = false,
    ) = AppearanceSettings(accentId = accentId, mode = mode, finish = finish, reduceVisualEffects = reduceVisualEffects)

    private fun env(
        platform: LookPlatform,
        systemDark: Boolean = false,
        seed: Int? = null,
        glass: Boolean = false,
        lowPower: Boolean = false,
        thermal: Boolean = false,
        reduceTransparency: Boolean = false,
        highContrast: Boolean = false,
    ) = LookEnvironment(platform, systemDark, seed, glass, lowPower, thermal, reduceTransparency, highContrast)

    private class Named(
        val name: String,
        val settings: AppearanceSettings,
        val env: LookEnvironment,
        val tier: GlassTier,
        val ambient: Boolean,
        val reduced: Boolean = false,
        val surface: SurfaceTokens = SurfaceTokens.Dark,
        val accent: AccentPalette = AccentPalettes.boundless,
    )

    private val android = LookPlatform.Android
    private val ios = LookPlatform.Ios
    private val mac = LookPlatform.Mac
    private val glassFinish = ChromeFinish.Glass
    private val wallpaper = "materialYou"
    private val mono = "monochrome"

    private val named: List<Named> =
        listOf(
            Named(
                "system dark is dark and not amoled",
                settings(AppearanceMode.System),
                env(android, systemDark = true),
                GlassTier.Painted,
                true,
            ),
            Named("system light is light", settings(AppearanceMode.System), env(android), GlassTier.Painted, true, surface = light),
            Named("amoled ignores a light OS", settings(AppearanceMode.Amoled), env(ios), GlassTier.Painted, false, surface = amoled),
            Named(
                "light ignores a dark OS",
                settings(AppearanceMode.Light),
                env(mac, systemDark = true),
                GlassTier.Painted,
                true,
                surface = light,
            ),
            Named(
                "Mono on dark is silver",
                settings(accentId = mono),
                env(android),
                GlassTier.Painted,
                true,
                accent = AccentPalettes.monochrome,
            ),
            Named(
                "Mono on light is graphite",
                settings(AppearanceMode.Light, accentId = mono),
                env(android),
                GlassTier.Painted,
                true,
                surface = light,
                accent = AccentPalettes.monochromeInk,
            ),
            Named(
                "Mono on amoled is silver",
                settings(AppearanceMode.Amoled, accentId = mono),
                env(ios),
                GlassTier.Painted,
                false,
                surface = amoled,
                accent = AccentPalettes.monochrome,
            ),
            Named("Apple without glass support is Painted", settings(finish = glassFinish), env(ios), GlassTier.Painted, true),
            Named("a Mac without glass support is Painted", settings(finish = glassFinish), env(mac), GlassTier.Painted, true),
            Named("an iPhone with glass support is Real", settings(finish = glassFinish), env(ios, glass = true), GlassTier.Real, true),
            Named("a Mac with glass support is Real", settings(finish = glassFinish), env(mac, glass = true), GlassTier.Real, true),
            Named(
                "Apple with reduce transparency is Painted",
                settings(finish = glassFinish),
                env(ios, glass = true, reduceTransparency = true),
                GlassTier.Painted,
                true,
            ),
            Named(
                "Apple with reduce visual effects keeps real glass",
                settings(finish = glassFinish, reduceVisualEffects = true),
                env(mac, glass = true),
                GlassTier.Real,
                false,
                reduced = true,
            ),
            Named(
                "Apple in low power keeps real glass but trims effects",
                settings(finish = glassFinish),
                env(ios, glass = true, lowPower = true),
                GlassTier.Real,
                false,
                reduced = true,
            ),
            Named(
                "Apple at thermal critical keeps real glass",
                settings(finish = glassFinish),
                env(ios, glass = true, thermal = true),
                GlassTier.Real,
                false,
                reduced = true,
            ),
            Named("Android Liquid Glass is Painted", settings(finish = glassFinish), env(android), GlassTier.Painted, true),
            Named(
                "Android Liquid Glass is Painted and has no ambient backdrop when reduced",
                settings(finish = glassFinish, reduceVisualEffects = true),
                env(android),
                GlassTier.Painted,
                false,
                reduced = true,
            ),
            Named(
                "Android thermal critical counts as reduced",
                settings(finish = glassFinish),
                env(android, thermal = true),
                GlassTier.Painted,
                false,
                reduced = true,
            ),
            Named(
                "Android low power counts as reduced",
                settings(finish = glassFinish),
                env(android, lowPower = true),
                GlassTier.Painted,
                false,
                reduced = true,
            ),
            Named("a stored Normal finish still resolves to glass", settings(), env(mac, glass = true), GlassTier.Real, true),
            Named("Wallpaper with no seed is Default", settings(accentId = wallpaper), env(android), GlassTier.Painted, true),
            Named(
                "Wallpaper with a seed on Android is the system accent",
                settings(accentId = wallpaper),
                env(android, seed = seed),
                GlassTier.Painted,
                true,
                accent = AccentPalettes.systemAccent(seed),
            ),
            Named(
                "Wallpaper with a seed on a Mac is the system accent",
                settings(accentId = wallpaper),
                env(mac, seed = seed),
                GlassTier.Painted,
                true,
                accent = AccentPalettes.systemAccent(seed),
            ),
            Named(
                "Wallpaper with a seed on an iPhone is Default",
                settings(accentId = wallpaper),
                env(ios, seed = seed),
                GlassTier.Painted,
                true,
            ),
            Named("a stored unknown accent id is Default", settings(accentId = "chartreuse"), env(android), GlassTier.Painted, true),
            Named(
                "the old Nova name is Nova",
                settings(accentId = "cosmicOrange"),
                env(android),
                GlassTier.Painted,
                true,
                accent = AccentPalettes.nova,
            ),
        )

    @Test
    fun `the named special cases resolve to their literal answers`() {
        for (case in named) {
            val look = LookResolver.resolve(case.settings, case.env)
            assertEquals(case.surface, look.surface, "${case.name}: surface")
            assertEquals(case.surface != light, look.dark, "${case.name}: dark")
            assertEquals(case.tier, look.tier, "${case.name}: tier")
            assertEquals(case.ambient, look.ambient, "${case.name}: ambient")
            assertEquals(case.reduced, look.effectsReduced, "${case.name}: reduced")
            assertEquals(case.accent, look.accent, "${case.name}: accent")
        }
    }

    private class Row(
        val settings: AppearanceSettings,
        val env: LookEnvironment,
    ) {
        override fun toString(): String =
            "mode=${settings.mode} finish=${settings.finish} accent=${settings.accentId} " +
                "reduceFx=${settings.reduceVisualEffects} platform=${env.platform} osDark=${env.systemDark} " +
                "seed=${env.systemAccentSeed != null} glass=${env.supportsLiquidGlass} lowPower=${env.lowPower} " +
                "thermal=${env.thermalCritical} reduceTransparency=${env.reduceTransparency} highContrast=${env.highContrast}"
    }

    private val bools = listOf(false, true)

    private companion object {
        /** Seven independent flags: reduce effects, OS dark, glass support, low power, thermal, reduce transparency, contrast. */
        const val FLAG_COMBINATIONS = 128
    }

    /** Every mode, finish, platform and flag with the default accent. */
    private fun flagRows(): List<Row> {
        val rows = ArrayList<Row>()
        for (mode in AppearanceMode.entries) {
            for (finish in ChromeFinish.entries) {
                for (platform in LookPlatform.entries) {
                    for (flags in 0 until FLAG_COMBINATIONS) {
                        fun flag(bit: Int) = flags and (1 shl bit) != 0
                        rows +=
                            Row(
                                settings(mode, finish, reduceVisualEffects = flag(0)),
                                env(platform, flag(1), null, flag(2), flag(3), flag(4), flag(5), flag(6)),
                            )
                    }
                }
            }
        }
        return rows
    }

    /** Every accent kind against every mode, platform, OS brightness and seed. */
    private fun accentRows(): List<Row> {
        val rows = ArrayList<Row>()
        for (accentId in listOf("boundless", "monochrome", "materialYou", "chartreuse")) {
            for (mode in AppearanceMode.entries) {
                for (platform in LookPlatform.entries) {
                    for (osDark in bools) {
                        for (withSeed in bools) {
                            val chosen = settings(mode, ChromeFinish.Glass, accentId)
                            rows += Row(chosen, env(platform, osDark, if (withSeed) seed else null, glass = true))
                            rows += Row(chosen.copy(finish = ChromeFinish.Flat), env(platform, osDark, if (withSeed) seed else null))
                        }
                    }
                }
            }
        }
        return rows
    }

    private fun expectedDark(row: Row): Boolean =
        when (row.settings.mode) {
            AppearanceMode.System -> row.env.systemDark
            AppearanceMode.Light -> false
            AppearanceMode.Dark -> true
            AppearanceMode.Amoled -> true
        }

    private fun expectedSurface(row: Row): SurfaceTokens =
        when (row.settings.mode) {
            AppearanceMode.System -> if (row.env.systemDark) dark else light
            AppearanceMode.Light -> light
            AppearanceMode.Dark -> dark
            AppearanceMode.Amoled -> amoled
        }

    private fun expectedReduced(row: Row): Boolean = row.settings.reduceVisualEffects || row.env.lowPower || row.env.thermalCritical

    private fun expectedTier(row: Row): GlassTier =
        when (row.env.platform) {
            LookPlatform.Android, LookPlatform.Windows -> {
                GlassTier.Painted
            }

            LookPlatform.Ios, LookPlatform.Mac -> {
                val realAllowed = row.env.supportsLiquidGlass && !row.env.reduceTransparency
                if (realAllowed) GlassTier.Real else GlassTier.Painted
            }
        }

    private fun expectedAccent(row: Row): AccentPalette {
        val onDark = expectedDark(row)
        val seedValue = row.env.systemAccentSeed
        return when (row.settings.accentId) {
            "monochrome" -> {
                if (onDark) AccentPalettes.monochrome else AccentPalettes.monochromeInk
            }

            "materialYou" -> {
                if (seedValue != null && row.env.platform != LookPlatform.Ios) {
                    AccentPalettes.systemAccent(seedValue)
                } else {
                    AccentPalettes.boundless
                }
            }

            else -> {
                AccentPalettes.boundless
            }
        }
    }

    private fun check(row: Row) {
        val look = LookResolver.resolve(row.settings, row.env)
        val label = row.toString()
        assertEquals(expectedDark(row), look.dark, "dark: $label")
        assertEquals(expectedSurface(row), look.surface, "surface: $label")
        assertEquals(expectedReduced(row), look.effectsReduced, "reduced: $label")
        assertEquals(expectedTier(row), look.tier, "tier: $label")
        assertEquals(
            !expectedReduced(row) && row.settings.mode != AppearanceMode.Amoled,
            look.ambient,
            "ambient: $label",
        )
        assertEquals(expectedAccent(row), look.accent, "accent: $label")
        assertEquals(row.settings.uiFont, look.uiFont, "font: $label")
        assertEquals(row.env.highContrast, look.highContrast, "high contrast: $label")
        assertEquals(look.dark, look.surface.isDark, "surface follows dark: $label")
        // Tier rules of the platforms: Android and Windows never have real glass, and no platform is ever flat.
        val paints = row.env.platform == LookPlatform.Android || row.env.platform == LookPlatform.Windows
        if (paints) assertTrue(look.tier != GlassTier.Real, "painted platform real: $label")
        assertTrue(look.tier != GlassTier.Flat, "flat: $label")
        if (look.effectsReduced) assertFalse(look.ambient, "reduced ambient: $label")
        if (look.surface == amoled) assertFalse(look.ambient, "amoled stays black: $label")
        if (look.surface == amoled) assertEquals(AppearanceMode.Amoled, row.settings.mode, "amoled only by choice: $label")
    }

    @Test
    fun `every combination of mode finish platform and flag resolves as the table says`() {
        val rows = flagRows()
        assertTrue(rows.size >= 200, "rows ${rows.size}")
        rows.forEach(::check)
    }

    @Test
    fun `every accent kind resolves as the table says on every mode and platform`() {
        val rows = accentRows()
        assertTrue(rows.size >= 200, "rows ${rows.size}")
        rows.forEach(::check)
    }

    @Test
    fun `the matrix reaches every tier and both ambient answers`() {
        val looks = flagRows().map { LookResolver.resolve(it.settings, it.env) }
        assertEquals(setOf(GlassTier.Painted, GlassTier.Real), looks.map { it.tier }.toSet())
        assertEquals(bools.toSet(), looks.map { it.ambient }.toSet())
        assertEquals(setOf(light, dark, amoled), looks.map { it.surface }.toSet())
    }

    @Test
    fun `the resolver never rewrites the stored settings`() {
        for (row in accentRows()) {
            val before = row.settings.copy()
            LookResolver.resolve(row.settings, row.env)
            assertEquals(before, row.settings)
        }
    }
}
