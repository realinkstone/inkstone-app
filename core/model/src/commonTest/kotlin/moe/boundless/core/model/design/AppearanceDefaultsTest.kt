package moe.boundless.core.model.design

import kotlin.test.Test
import kotlin.test.assertEquals

class AppearanceDefaultsTest {
    @Test
    fun `a first run on Android and iPhone uses the plain defaults`() {
        assertEquals(AppearanceSettings(), AppearanceDefaults.firstRun(LookPlatform.Android))
        assertEquals(AppearanceSettings(), AppearanceDefaults.firstRun(LookPlatform.Ios))
    }

    @Test
    fun `a first run on Windows uses the plain defaults`() {
        assertEquals(AppearanceSettings(), AppearanceDefaults.firstRun(LookPlatform.Windows))
    }

    @Test
    fun `only the Apple platforms are Apple`() {
        assertEquals(listOf(false, true, true, false), LookPlatform.entries.map { it.isApple })
        assertEquals(listOf(true, false, true, true), LookPlatform.entries.map { it.offersWallpaperAccent })
    }

    @Test
    fun `a first run on a Mac starts at Liquid Glass and AMOLED`() {
        val settings = AppearanceDefaults.firstRun(LookPlatform.Mac)
        assertEquals(ChromeFinish.Glass, settings.finish)
        assertEquals(AppearanceMode.Amoled, settings.mode)
    }

    @Test
    fun `a Mac first run changes nothing else`() {
        val mac = AppearanceDefaults.firstRun(LookPlatform.Mac)
        assertEquals(AppearanceSettings(), mac.copy(mode = AppearanceMode.Dark, finish = ChromeFinish.Flat))
    }

    @Test
    fun `a Mac first run on macOS 26 resolves to real glass over a pure black page`() {
        val look =
            LookResolver.resolve(
                AppearanceDefaults.firstRun(LookPlatform.Mac),
                LookEnvironment(platform = LookPlatform.Mac, supportsLiquidGlass = true),
            )
        assertEquals(GlassTier.Real, look.tier)
        assertEquals(SurfaceTokens.Amoled, look.surface)
        assertEquals(false, look.ambient, "no colored haze on AMOLED")
    }

    @Test
    fun `a Mac first run on an older macOS resolves to painted glass over black`() {
        val look =
            LookResolver.resolve(
                AppearanceDefaults.firstRun(LookPlatform.Mac),
                LookEnvironment(platform = LookPlatform.Mac, supportsLiquidGlass = false),
            )
        assertEquals(GlassTier.Painted, look.tier)
        assertEquals(SurfaceTokens.Amoled, look.surface)
        assertEquals(false, look.ambient)
    }

    @Test
    fun `an Android first run resolves to the default look`() {
        val look = LookResolver.resolve(AppearanceDefaults.firstRun(LookPlatform.Android), LookEnvironment(LookPlatform.Android))
        assertEquals(ResolvedLook.Default, look)
    }
}
