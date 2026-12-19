package moe.boundless.kmp.ui.theme

import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.GlassTier
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.design.LookResolver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What the Android signals mean to the resolver. */
class LookEnvironmentsTest {
    private fun environment(
        systemDark: Boolean = false,
        seed: Int? = null,
        lowPower: Boolean = false,
        thermal: Int = 0,
        highContrast: Boolean = false,
    ) = LookEnvironments.of(systemDark, seed, lowPower, thermal, highContrast)

    @Test
    fun `an Android environment has no real glass and no reduce transparency`() {
        val e = environment(systemDark = true, seed = 0xFF3366CC.toInt(), lowPower = true, highContrast = true)
        assertEquals(LookPlatform.Android, e.platform)
        assertFalse(e.supportsLiquidGlass)
        assertFalse(e.reduceTransparency)
        assertTrue(e.systemDark)
        assertEquals(0xFF3366CC.toInt(), e.systemAccentSeed)
        assertTrue(e.lowPower)
        assertTrue(e.highContrast)
    }

    @Test
    fun `nothing special on is an environment with every flag off`() {
        val e = environment()
        assertFalse(e.systemDark)
        assertNull(e.systemAccentSeed)
        assertFalse(e.lowPower)
        assertFalse(e.thermalCritical)
        assertFalse(e.highContrast)
    }

    @Test
    fun `the critical thermal status and above hold effects down`() {
        // THERMAL_STATUS_NONE 0, LIGHT 1, MODERATE 2, SEVERE 3, CRITICAL 4, EMERGENCY 5, SHUTDOWN 6.
        assertEquals(listOf(false, false, false, false, true, true, true), (0..6).map { environment(thermal = it).thermalCritical })
    }

    @Test
    fun `battery saver reduces the effects of Liquid Glass but keeps the painted tier`() {
        val settings = AppearanceSettings(finish = ChromeFinish.Glass)
        val on = LookResolver.resolve(settings, environment(lowPower = true))
        assertEquals(GlassTier.Painted, on.tier)
        assertTrue(on.effectsReduced)
        assertFalse(on.ambient)
        val off = LookResolver.resolve(settings, environment())
        assertEquals(GlassTier.Painted, off.tier)
        assertFalse(off.effectsReduced)
        assertTrue(off.ambient)
    }

    @Test
    fun `a hot device holds the effects down too`() {
        val hot = LookResolver.resolve(AppearanceSettings(finish = ChromeFinish.Glass), environment(thermal = 4))
        assertTrue(hot.effectsReduced)
        assertFalse(hot.ambient)
    }

    @Test
    fun `high contrast text reaches the look`() {
        assertTrue(LookResolver.resolve(AppearanceSettings(), environment(highContrast = true)).highContrast)
        assertFalse(LookResolver.resolve(AppearanceSettings(), environment()).highContrast)
    }

    @Test
    fun `the system display mode follows the phone and never goes amoled`() {
        val system = AppearanceSettings(mode = AppearanceMode.System)
        val dark = LookResolver.resolve(system, environment(systemDark = true))
        assertTrue(dark.dark)
        assertEquals(PreviewLooks.of(ChromeFinish.Flat, AppearanceMode.Dark).surface, dark.surface)
        assertFalse(LookResolver.resolve(system, environment(systemDark = false)).dark)
    }

    @Test
    fun `the wallpaper accent takes the seed and falls back to default without one`() {
        val settings = AppearanceSettings(accentId = AccentPalettes.WALLPAPER_ID)
        val withSeed = LookResolver.resolve(settings, environment(seed = 0xFF3366CC.toInt()))
        assertEquals(AccentPalettes.WALLPAPER_ID, withSeed.accent.id)
        val without = LookResolver.resolve(settings, environment())
        assertEquals(AccentPalettes.DEFAULT_ID, without.accent.id)
    }
}
