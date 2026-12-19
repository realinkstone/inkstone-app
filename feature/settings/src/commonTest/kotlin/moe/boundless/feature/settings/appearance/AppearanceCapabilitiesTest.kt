package moe.boundless.feature.settings.appearance

import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.LookEnvironment
import moe.boundless.core.model.design.LookPlatform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The Dart cases of the Wallpaper swatch: absent without a system color, absent on iOS even with one, present on Android and Mac. */
class AppearanceCapabilitiesTest {
    private val plain = AppearanceSettings()
    private val cached = AppearanceSettings(systemAccentSeed = SEED)

    @Test
    fun `Wallpaper is not offered without a system color`() {
        assertFalse(wallpaperOffered(LookEnvironment(platform = LookPlatform.Android), plain))
        assertFalse(wallpaperOffered(LookEnvironment(platform = LookPlatform.Mac), plain))
    }

    @Test
    fun `Wallpaper is offered on Android and Mac with a system color`() {
        assertTrue(wallpaperOffered(LookEnvironment(platform = LookPlatform.Android, systemAccentSeed = SEED), plain))
        assertTrue(wallpaperOffered(LookEnvironment(platform = LookPlatform.Mac, systemAccentSeed = SEED), plain))
    }

    @Test
    fun `Wallpaper is never offered on an iPhone even with a cached color`() {
        assertFalse(wallpaperOffered(LookEnvironment(platform = LookPlatform.Ios, systemAccentSeed = SEED), plain))
        assertFalse(wallpaperOffered(LookEnvironment(platform = LookPlatform.Ios), cached))
    }

    @Test
    fun `a cached color offers Wallpaper before the platform has said one`() {
        assertTrue(wallpaperOffered(LookEnvironment(platform = LookPlatform.Android), cached))
        assertTrue(wallpaperOffered(LookEnvironment(platform = LookPlatform.Mac), cached))
    }

    @Test
    fun `the live color wins over the cached one`() {
        val live = LookEnvironment(platform = LookPlatform.Mac, systemAccentSeed = OTHER_SEED)

        assertEquals(OTHER_SEED, effectiveEnvironment(live, cached).systemAccentSeed)
    }

    @Test
    fun `the cached color fills a missing live one`() {
        val bare = LookEnvironment(platform = LookPlatform.Mac)

        assertEquals(SEED, effectiveEnvironment(bare, cached).systemAccentSeed)
    }

    @Test
    fun `an environment with nothing cached is left as it is`() {
        val bare = LookEnvironment(platform = LookPlatform.Mac)

        assertSame(bare, effectiveEnvironment(bare, plain))
    }

    @Test
    fun `Liquid Glass is always supported on Android`() {
        assertTrue(liquidGlassSupported(LookEnvironment(platform = LookPlatform.Android)))
    }

    @Test
    fun `Liquid Glass needs an OS with real glass on iPhone and Mac`() {
        for (platform in listOf(LookPlatform.Ios, LookPlatform.Mac)) {
            assertFalse(liquidGlassSupported(LookEnvironment(platform = platform)), "$platform without glass")
            assertTrue(liquidGlassSupported(LookEnvironment(platform = platform, supportsLiquidGlass = true)), "$platform with glass")
        }
    }
}
