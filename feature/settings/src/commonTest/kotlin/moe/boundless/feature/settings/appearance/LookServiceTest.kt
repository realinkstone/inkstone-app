package moe.boundless.feature.settings.appearance

import app.cash.turbine.test
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.GlassTier
import moe.boundless.core.model.design.LookEnvironment
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.core.model.design.SurfaceTokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LookServiceTest {
    @Test
    fun `the look is the default one before the service starts`() =
        runAppearanceTest(start = false) {
            assertEquals(ResolvedLook.Default, look)
        }

    @Test
    fun `starting asks for the first run of its platform`() =
        runAppearanceTest {
            assertEquals(listOf(LookPlatform.Android), preferences.firstRuns)
            // Liquid Glass is the only look, so a fresh Android install draws the painted tier.
            assertEquals(GlassTier.Painted, look.tier)
            assertEquals(ResolvedLook.Default.dark, look.dark)
        }

    @Test
    fun `starting on a Mac stores the Mac first run and shows it`() =
        runAppearanceTest(platform = LookPlatform.Mac, stored = false) {
            assertEquals(listOf(LookPlatform.Mac), preferences.firstRuns)
            assertEquals(AppearanceMode.Amoled, preferences.current.mode)
            assertEquals(ChromeFinish.Glass, preferences.current.finish)
            assertEquals(SurfaceTokens.Amoled, look.surface)
            // This Mac has no real glass yet, so the glass is painted.
            assertEquals(GlassTier.Painted, look.tier)
        }

    @Test
    fun `a Mac with real glass over AMOLED shows the real tier and a pure black page with no ambient backdrop`() =
        runAppearanceTest(platform = LookPlatform.Mac, stored = false) {
            feed(LookEnvironment(platform = LookPlatform.Mac, supportsLiquidGlass = true))

            assertEquals(GlassTier.Real, look.tier)
            assertEquals(SurfaceTokens.Amoled, look.surface)
            assertFalse(look.ambient)
        }

    @Test
    fun `a Mac with real glass over the Dark surface shows the ambient backdrop`() =
        runAppearanceTest(
            platform = LookPlatform.Mac,
            initial = AppearanceSettings(mode = AppearanceMode.Dark, finish = ChromeFinish.Glass),
            stored = true,
        ) {
            feed(LookEnvironment(platform = LookPlatform.Mac, supportsLiquidGlass = true))

            assertEquals(GlassTier.Real, look.tier)
            assertTrue(look.ambient)
        }

    @Test
    fun `a stored document is not replaced by the first run`() =
        runAppearanceTest(platform = LookPlatform.Mac, initial = AppearanceSettings(mode = AppearanceMode.Light), stored = true) {
            assertEquals(AppearanceMode.Light, preferences.current.mode)
            assertFalse(look.dark)
            assertEquals(SurfaceTokens.Light, look.surface)
        }

    @Test
    fun `starting adopts the platform in the hub`() =
        runAppearanceTest(platform = LookPlatform.Ios, environment = LookEnvironment(platform = LookPlatform.Android)) {
            assertEquals(LookPlatform.Ios, hub.environment.value.platform)
        }

    @Test
    fun `starting twice runs the first run once`() =
        runAppearanceTest(platform = LookPlatform.Mac, stored = false) {
            service.start(LookPlatform.Android)
            settle()

            assertEquals(listOf(LookPlatform.Mac), preferences.firstRuns)
            assertEquals(LookPlatform.Mac, hub.environment.value.platform)
        }

    @Test
    fun `the look follows a change of the settings`() =
        runAppearanceTest {
            change { it.copy(mode = AppearanceMode.Light) }
            assertFalse(look.dark)
            assertEquals(SurfaceTokens.Light, look.surface)

            change { it.copy(mode = AppearanceMode.Amoled, accentId = "mint") }
            assertEquals(SurfaceTokens.Amoled, look.surface)
            assertEquals(AccentPalettes.mint.tint, look.accent.tint)
        }

    @Test
    fun `the look follows the OS dark mode only for the System display`() =
        runAppearanceTest(initial = AppearanceSettings(mode = AppearanceMode.System)) {
            feed(LookEnvironment(platform = LookPlatform.Android, systemDark = false))
            assertFalse(look.dark)

            feed(LookEnvironment(platform = LookPlatform.Android, systemDark = true))
            assertTrue(look.dark)
            assertEquals(SurfaceTokens.Dark, look.surface)

            change { it.copy(mode = AppearanceMode.Light) }
            assertFalse(look.dark)
        }

    @Test
    fun `low power and heat hold the effects down`() =
        runAppearanceTest {
            feed(LookEnvironment(platform = LookPlatform.Android, lowPower = true))
            assertTrue(look.effectsReduced)

            feed(LookEnvironment(platform = LookPlatform.Android, thermalCritical = true))
            assertTrue(look.effectsReduced)

            feed(LookEnvironment(platform = LookPlatform.Android))
            assertFalse(look.effectsReduced)
        }

    @Test
    fun `Reduce Visual Effects holds the effects down and takes the ambient backdrop away`() =
        runAppearanceTest(initial = AppearanceSettings(finish = ChromeFinish.Glass)) {
            assertTrue(look.ambient)

            change { it.copy(reduceVisualEffects = true) }

            assertTrue(look.effectsReduced)
            assertFalse(look.ambient)
            assertEquals(GlassTier.Painted, look.tier)
        }

    @Test
    fun `Android glass is painted whatever the OS says`() =
        runAppearanceTest(initial = AppearanceSettings(finish = ChromeFinish.Glass)) {
            assertEquals(GlassTier.Painted, look.tier)

            feed(LookEnvironment(platform = LookPlatform.Android, supportsLiquidGlass = true, reduceTransparency = true))
            assertEquals(GlassTier.Painted, look.tier)
        }

    @Test
    fun `Apple glass is real only with support and Reduce Transparency off and painted otherwise`() =
        runAppearanceTest(platform = LookPlatform.Ios, initial = AppearanceSettings(finish = ChromeFinish.Glass)) {
            assertEquals(GlassTier.Painted, look.tier)

            feed(LookEnvironment(platform = LookPlatform.Ios, supportsLiquidGlass = true))
            assertEquals(GlassTier.Real, look.tier)

            feed(LookEnvironment(platform = LookPlatform.Ios, supportsLiquidGlass = true, reduceTransparency = true))
            assertEquals(GlassTier.Painted, look.tier)
        }

    @Test
    fun `the Wallpaper accent takes the OS color on Android and Mac`() =
        runAppearanceTest(initial = AppearanceSettings(accentId = AccentPalettes.WALLPAPER_ID)) {
            assertEquals(AccentPalettes.boundless.id, look.accent.id)

            feed(LookEnvironment(platform = LookPlatform.Android, systemAccentSeed = SEED))
            assertEquals(AccentPalettes.systemAccent(SEED).tint, look.accent.tint)

            feed(LookEnvironment(platform = LookPlatform.Mac, systemAccentSeed = OTHER_SEED))
            assertEquals(AccentPalettes.systemAccent(OTHER_SEED).tint, look.accent.tint)
        }

    @Test
    fun `the Wallpaper accent shows Default on an iPhone and keeps its id`() =
        runAppearanceTest(platform = LookPlatform.Ios, initial = AppearanceSettings(accentId = AccentPalettes.WALLPAPER_ID)) {
            feed(LookEnvironment(platform = LookPlatform.Ios, systemAccentSeed = SEED))

            assertEquals(AccentPalettes.boundless.id, look.accent.id)
            assertEquals(AccentPalettes.WALLPAPER_ID, preferences.current.accentId)
        }

    @Test
    fun `a cached OS color shows before the platform has said one`() =
        runAppearanceTest(initial = AppearanceSettings(accentId = AccentPalettes.WALLPAPER_ID, systemAccentSeed = SEED)) {
            assertEquals(AccentPalettes.systemAccent(SEED).tint, look.accent.tint)

            feed(LookEnvironment(platform = LookPlatform.Android, systemAccentSeed = OTHER_SEED))
            assertEquals(AccentPalettes.systemAccent(OTHER_SEED).tint, look.accent.tint)
        }

    @Test
    fun `the OS color is cached for the next launch`() =
        runAppearanceTest {
            feed(LookEnvironment(platform = LookPlatform.Android, systemAccentSeed = SEED))
            assertEquals(SEED, preferences.current.systemAccentSeed)

            feed(LookEnvironment(platform = LookPlatform.Android, systemAccentSeed = OTHER_SEED))
            assertEquals(OTHER_SEED, preferences.current.systemAccentSeed)
        }

    @Test
    fun `a platform that goes without a color keeps the cached one`() =
        runAppearanceTest(initial = AppearanceSettings(systemAccentSeed = SEED)) {
            feed(LookEnvironment(platform = LookPlatform.Android, systemAccentSeed = null))

            assertEquals(SEED, preferences.current.systemAccentSeed)
        }

    @Test
    fun `an iPhone never caches an OS color`() =
        runAppearanceTest(platform = LookPlatform.Ios) {
            feed(LookEnvironment(platform = LookPlatform.Ios, systemAccentSeed = SEED))

            assertNull(preferences.current.systemAccentSeed)
        }

    @Test
    fun `a change that leaves the look alone is not published again`() =
        runAppearanceTest {
            service.look.test {
                assertEquals(GlassTier.Painted, awaitItem().tier)

                change { it.copy(artworkOpacity = 40) }
                feed(LookEnvironment(platform = LookPlatform.Android))
                expectNoEvents()

                change { it.copy(mode = AppearanceMode.Light) }
                assertFalse(awaitItem().dark)
                expectNoEvents()
            }
        }

    @Test
    fun `a larger interface text size is a change of the look`() =
        runAppearanceTest {
            service.look.test {
                assertEquals(1.0, awaitItem().textScale)

                change { it.copy(uiTextScale = 1.2) }

                assertEquals(1.2, awaitItem().textScale)
            }
        }

    @Test
    fun `a store that fails is logged and the look still follows the hub`() =
        runAppearanceTest(platform = LookPlatform.Mac, stored = false, start = false) {
            preferences.failing = true
            start(LookPlatform.Mac)
            preferences.failing = false

            assertTrue(errors.records.any { "first run" in it }, errors.records.toString())
            feed(LookEnvironment(platform = LookPlatform.Mac, lowPower = true))
            assertTrue(look.effectsReduced)
        }

    @Test
    fun `a seed that cannot be written is logged and later seeds still are`() =
        runAppearanceTest {
            preferences.failing = true
            feed(LookEnvironment(platform = LookPlatform.Android, systemAccentSeed = SEED))
            preferences.failing = false

            assertTrue(errors.records.any { "system accent" in it }, errors.records.toString())
            assertNull(preferences.current.systemAccentSeed)

            feed(LookEnvironment(platform = LookPlatform.Android, systemAccentSeed = OTHER_SEED))
            assertEquals(OTHER_SEED, preferences.current.systemAccentSeed)
        }
}
