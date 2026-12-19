package moe.boundless.core.model.design

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class LookResolverTest {
    private val seed = 0xFF3F6FE0.toInt()

    private fun android(
        systemDark: Boolean = false,
        seed: Int? = null,
        lowPower: Boolean = false,
        thermalCritical: Boolean = false,
        highContrast: Boolean = false,
    ) = LookEnvironment(
        platform = LookPlatform.Android,
        systemDark = systemDark,
        systemAccentSeed = seed,
        lowPower = lowPower,
        thermalCritical = thermalCritical,
        highContrast = highContrast,
    )

    private fun apple(
        platform: LookPlatform = LookPlatform.Ios,
        supportsLiquidGlass: Boolean = true,
        lowPower: Boolean = false,
        thermalCritical: Boolean = false,
        reduceTransparency: Boolean = false,
        highContrast: Boolean = false,
    ) = LookEnvironment(
        platform = platform,
        supportsLiquidGlass = supportsLiquidGlass,
        lowPower = lowPower,
        thermalCritical = thermalCritical,
        reduceTransparency = reduceTransparency,
        highContrast = highContrast,
    )

    private val glass = AppearanceSettings(finish = ChromeFinish.Glass)

    @Test
    fun `the plain defaults resolve to the preview look`() {
        assertEquals(ResolvedLook.Default, LookResolver.resolve(AppearanceSettings(), android()))
    }

    @Test
    fun `the preview look is dark with the default accent and painted glass`() {
        val look = ResolvedLook.Default
        assertTrue(look.dark)
        assertEquals(AccentPalettes.boundless, look.accent)
        assertEquals(GlassTier.Painted, look.tier)
        assertEquals(SurfaceTokens.Dark, look.surface)
        assertTrue(look.ambient)
        assertTrue(look.isGlass)
    }

    @Test
    fun `system on a dark OS is dark and never AMOLED`() {
        val look = LookResolver.resolve(AppearanceSettings(mode = AppearanceMode.System), android(systemDark = true))
        assertTrue(look.dark)
        assertEquals(SurfaceTokens.Dark, look.surface)
        assertNotEquals(SurfaceTokens.Amoled, look.surface)
    }

    @Test
    fun `system on a light OS is light`() {
        val look = LookResolver.resolve(AppearanceSettings(mode = AppearanceMode.System), android(systemDark = false))
        assertFalse(look.dark)
        assertEquals(SurfaceTokens.Light, look.surface)
    }

    @Test
    fun `light and dark ignore the OS`() {
        val light = LookResolver.resolve(AppearanceSettings(mode = AppearanceMode.Light), android(systemDark = true))
        assertEquals(SurfaceTokens.Light, light.surface)
        assertFalse(light.dark)
        val dark = LookResolver.resolve(AppearanceSettings(mode = AppearanceMode.Dark), android(systemDark = false))
        assertEquals(SurfaceTokens.Dark, dark.surface)
        assertTrue(dark.dark)
    }

    @Test
    fun `AMOLED is dark with the black page whatever the OS says`() {
        for (osDark in listOf(true, false)) {
            val look = LookResolver.resolve(AppearanceSettings(mode = AppearanceMode.Amoled), android(systemDark = osDark))
            assertTrue(look.dark)
            assertEquals(SurfaceTokens.Amoled, look.surface)
            assertEquals(0xFF000000.toInt(), look.surface.background)
            assertEquals(0xFF0D0F18.toInt(), look.surface.surfaceSolid)
        }
    }

    @Test
    fun `Mono flips by surface`() {
        val mono = AppearanceSettings(accentId = AccentPalettes.MONOCHROME_ID)
        for (mode in listOf(AppearanceMode.Dark, AppearanceMode.Amoled)) {
            val look = LookResolver.resolve(mono.copy(mode = mode), android())
            assertEquals(AccentPalettes.monochrome, look.accent)
            assertTrue(Argb.luminance(look.accent.accent.first()) > 0.8)
            assertTrue(Argb.luminance(look.accent.onAccent) < 0.1)
        }
        val light = LookResolver.resolve(mono.copy(mode = AppearanceMode.Light), android())
        assertEquals(AccentPalettes.monochromeInk, light.accent)
        assertTrue(Argb.luminance(light.accent.accent.first()) < 0.1)
        assertEquals(Argb.WHITE, light.accent.onAccent)
    }

    @Test
    fun `Mono under System follows the OS`() {
        val mono = AppearanceSettings(accentId = AccentPalettes.MONOCHROME_ID, mode = AppearanceMode.System)
        assertEquals(AccentPalettes.monochrome, LookResolver.resolve(mono, android(systemDark = true)).accent)
        assertEquals(AccentPalettes.monochromeInk, LookResolver.resolve(mono, android(systemDark = false)).accent)
    }

    @Test
    fun `every other accent keeps its own palette on a light surface`() {
        val look = LookResolver.resolve(AppearanceSettings(accentId = "void", mode = AppearanceMode.Light), android())
        assertEquals(AccentPalettes.bonePalette, look.accent)
        assertEquals(Argb.WHITE, look.accent.onAccent)
    }

    @Test
    fun `a stored unknown accent id is Default`() {
        val look = LookResolver.resolve(AppearanceSettings(accentId = "chartreuse"), android())
        assertEquals(AccentPalettes.boundless, look.accent)
        assertEquals("chartreuse", AppearanceSettings(accentId = "chartreuse").accentId)
    }

    @Test
    fun `the old Nova name reads as Nova`() {
        val look = LookResolver.resolve(AppearanceSettings(accentId = "cosmicOrange"), android())
        assertEquals(AccentPalettes.nova, look.accent)
    }

    @Test
    fun `Wallpaper takes the OS seed on Android and Mac`() {
        val wallpaper = AppearanceSettings(accentId = AccentPalettes.WALLPAPER_ID)
        val expected = AccentPalettes.systemAccent(seed)
        assertEquals(expected, LookResolver.resolve(wallpaper, android(seed = seed)).accent)
        assertEquals(
            expected,
            LookResolver.resolve(wallpaper, LookEnvironment(platform = LookPlatform.Mac, systemAccentSeed = seed)).accent,
        )
        assertEquals(AccentPalettes.WALLPAPER_ID, expected.id)
    }

    @Test
    fun `Wallpaper takes the OS accent on Windows too`() {
        val wallpaper = AppearanceSettings(accentId = AccentPalettes.WALLPAPER_ID)
        val env = LookEnvironment(platform = LookPlatform.Windows, systemAccentSeed = seed)
        assertEquals(AccentPalettes.systemAccent(seed), LookResolver.resolve(wallpaper, env).accent)
    }

    @Test
    fun `Windows Liquid Glass is Painted as on Android and is never asked about OS glass`() {
        val env = LookEnvironment(platform = LookPlatform.Windows, supportsLiquidGlass = true, reduceTransparency = true)
        val look = LookResolver.resolve(glass, env)
        assertEquals(GlassTier.Painted, look.tier)
        assertTrue(look.ambient)
    }

    @Test
    fun `Windows is painted glass`() {
        assertEquals(GlassTier.Painted, LookResolver.resolve(AppearanceSettings(), LookEnvironment(platform = LookPlatform.Windows)).tier)
    }

    @Test
    fun `Wallpaper with no seed is Default and the stored id stays`() {
        val wallpaper = AppearanceSettings(accentId = AccentPalettes.WALLPAPER_ID)
        val look = LookResolver.resolve(wallpaper, android(seed = null))
        assertEquals(AccentPalettes.boundless, look.accent)
        assertEquals("materialYou", wallpaper.accentId)
    }

    @Test
    fun `Wallpaper on an iPhone shows Default even with a seed`() {
        val wallpaper = AppearanceSettings(accentId = AccentPalettes.WALLPAPER_ID, systemAccentSeed = seed)
        val env = LookEnvironment(platform = LookPlatform.Ios, systemAccentSeed = seed)
        assertEquals(AccentPalettes.boundless, LookResolver.resolve(wallpaper, env).accent)
        assertEquals("materialYou", wallpaper.accentId)
        assertEquals(seed, wallpaper.systemAccentSeed)
    }

    @Test
    fun `the cached seed of the settings is not read by the resolver`() {
        val wallpaper = AppearanceSettings(accentId = AccentPalettes.WALLPAPER_ID, systemAccentSeed = seed)
        assertEquals(AccentPalettes.boundless, LookResolver.resolve(wallpaper, android(seed = null)).accent)
    }

    @Test
    fun `Wallpaper from a gray seed keeps its gray`() {
        val gray = 0xFF808080.toInt()
        val look = LookResolver.resolve(AppearanceSettings(accentId = AccentPalettes.WALLPAPER_ID), android(seed = gray))
        assertEquals(AccentPalettes.systemAccent(gray), look.accent)
    }

    @Test
    fun `an accent other than Wallpaper ignores the seed`() {
        val look = LookResolver.resolve(AppearanceSettings(accentId = "mint"), android(seed = seed))
        assertEquals(AccentPalettes.mint, look.accent)
    }

    @Test
    fun `a stored Normal finish is never flat on any platform`() {
        for (env in listOf(android(), apple(LookPlatform.Ios), apple(LookPlatform.Mac))) {
            val look = LookResolver.resolve(AppearanceSettings(finish = ChromeFinish.Flat), env)
            assertTrue(look.tier != GlassTier.Flat)
            assertTrue(look.isGlass)
        }
    }

    @Test
    fun `Apple with glass support gets real glass and the ambient backdrop`() {
        for (platform in listOf(LookPlatform.Ios, LookPlatform.Mac)) {
            val look = LookResolver.resolve(glass, apple(platform))
            assertEquals(GlassTier.Real, look.tier)
            assertTrue(look.ambient)
            assertTrue(look.isGlass)
        }
    }

    @Test
    fun `Apple without glass support gets painted glass`() {
        for (platform in listOf(LookPlatform.Ios, LookPlatform.Mac)) {
            val look = LookResolver.resolve(glass, apple(platform, supportsLiquidGlass = false))
            assertEquals(GlassTier.Painted, look.tier)
            assertTrue(look.ambient)
        }
    }

    @Test
    fun `Apple with reduce transparency gets painted glass`() {
        for (platform in listOf(LookPlatform.Ios, LookPlatform.Mac)) {
            val look = LookResolver.resolve(glass, apple(platform, reduceTransparency = true))
            assertEquals(GlassTier.Painted, look.tier)
            assertTrue(look.ambient)
        }
    }

    @Test
    fun `Apple with reduce visual effects keeps real glass`() {
        val look = LookResolver.resolve(glass.copy(reduceVisualEffects = true), apple())
        assertEquals(GlassTier.Real, look.tier)
        assertTrue(look.effectsReduced)
        assertFalse(look.ambient)
    }

    @Test
    fun `Apple in low power mode keeps real glass and trims effects`() {
        val look = LookResolver.resolve(glass, apple(lowPower = true))
        assertEquals(GlassTier.Real, look.tier)
        assertTrue(look.effectsReduced)
    }

    @Test
    fun `a critically hot Apple device keeps real glass and trims effects until it cools`() {
        val hot = LookResolver.resolve(glass, apple(thermalCritical = true))
        assertEquals(GlassTier.Real, hot.tier)
        assertTrue(hot.effectsReduced)
        val cool = LookResolver.resolve(glass, apple(thermalCritical = false))
        assertEquals(GlassTier.Real, cool.tier)
        assertFalse(cool.effectsReduced)
    }

    @Test
    fun `Android Liquid Glass is Painted with the ambient backdrop`() {
        val look = LookResolver.resolve(glass, android())
        assertEquals(GlassTier.Painted, look.tier)
        assertTrue(look.ambient)
    }

    @Test
    fun `Android Liquid Glass is Painted even if the OS claims glass support`() {
        val env = android().copy(supportsLiquidGlass = true, reduceTransparency = true)
        assertEquals(GlassTier.Painted, LookResolver.resolve(glass, env).tier)
    }

    @Test
    fun `Android Liquid Glass stays Painted when reduced and then has no ambient`() {
        val reducedByUser = LookResolver.resolve(glass.copy(reduceVisualEffects = true), android())
        assertEquals(GlassTier.Painted, reducedByUser.tier)
        assertFalse(reducedByUser.ambient)
        val lowPower = LookResolver.resolve(glass, android(lowPower = true))
        assertEquals(GlassTier.Painted, lowPower.tier)
        assertFalse(lowPower.ambient)
        val hot = LookResolver.resolve(glass, android(thermalCritical = true))
        assertEquals(GlassTier.Painted, hot.tier)
        assertFalse(hot.ambient)
    }

    @Test
    fun `thermal critical counts as reduced`() {
        assertTrue(LookResolver.resolve(AppearanceSettings(), android(thermalCritical = true)).effectsReduced)
    }

    @Test
    fun `low power holds effects down without touching the choice`() {
        val settings = AppearanceSettings()
        val look = LookResolver.resolve(settings, android(lowPower = true))
        assertTrue(look.effectsReduced)
        assertFalse(settings.reduceVisualEffects)
        assertFalse(LookResolver.resolve(settings, android(lowPower = false)).effectsReduced)
    }

    @Test
    fun `the readers own reduce choice holds effects down`() {
        assertTrue(LookResolver.resolve(AppearanceSettings(reduceVisualEffects = true), android()).effectsReduced)
    }

    @Test
    fun `an already cheaper tier is left alone when effects are reduced`() {
        val painted = LookResolver.resolve(glass, android()).tier
        assertEquals(painted, LookResolver.resolve(glass.copy(reduceVisualEffects = true), android()).tier)
        val real = LookResolver.resolve(AppearanceSettings(), apple()).tier
        assertEquals(real, LookResolver.resolve(AppearanceSettings(reduceVisualEffects = true), apple()).tier)
    }

    @Test
    fun `high contrast is carried and never changes the tier`() {
        val look = LookResolver.resolve(glass, apple(highContrast = true))
        assertTrue(look.highContrast)
        assertEquals(GlassTier.Real, look.tier)
        assertFalse(LookResolver.resolve(glass, apple()).highContrast)
    }

    @Test
    fun `the font choice is carried`() {
        assertEquals(UiFont.System, LookResolver.resolve(AppearanceSettings(uiFont = UiFont.System), android()).uiFont)
        assertEquals(UiFont.Bricolage, LookResolver.resolve(AppearanceSettings(), android()).uiFont)
    }

    @Test
    fun `resolving the same inputs twice gives equal looks`() {
        val settings = AppearanceSettings(accentId = "royal", mode = AppearanceMode.System, finish = ChromeFinish.Glass)
        val env = android(systemDark = true)
        assertEquals(LookResolver.resolve(settings, env), LookResolver.resolve(settings, env))
    }

    @Test
    fun `only Android and Mac offer the Wallpaper accent`() {
        assertTrue(LookPlatform.Android.offersWallpaperAccent)
        assertTrue(LookPlatform.Mac.offersWallpaperAccent)
        assertFalse(LookPlatform.Ios.offersWallpaperAccent)
        assertFalse(LookPlatform.Android.isApple)
        assertTrue(LookPlatform.Ios.isApple)
        assertTrue(LookPlatform.Mac.isApple)
    }
}
