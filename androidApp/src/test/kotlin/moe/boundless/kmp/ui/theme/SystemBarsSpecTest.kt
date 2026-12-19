package moe.boundless.kmp.ui.theme

import android.graphics.Color
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.SurfaceTokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The Flutter `system_bars_test`: icons contrast with the background, bars are transparent; plus black on AMOLED. */
class SystemBarsSpecTest {
    @Test
    fun `icons contrast with the background`() {
        assertFalse(SystemBarsSpec.of(SurfaceTokens.Dark).darkIcons, "dark page needs light icons")
        assertFalse(SystemBarsSpec.of(SurfaceTokens.Amoled).darkIcons, "black page needs light icons")
        assertTrue(SystemBarsSpec.of(SurfaceTokens.Light).darkIcons, "light page needs dark icons")
    }

    @Test
    fun `the status bar is transparent on every surface`() {
        for (surface in listOf(SurfaceTokens.Dark, SurfaceTokens.Amoled, SurfaceTokens.Light)) {
            assertEquals(Color.TRANSPARENT, SystemBarsSpec.of(surface).statusBarColor)
        }
    }

    @Test
    fun `the navigation bar is transparent except black on amoled`() {
        assertEquals(Color.TRANSPARENT, SystemBarsSpec.of(SurfaceTokens.Dark).navigationBarColor)
        assertEquals(Color.TRANSPARENT, SystemBarsSpec.of(SurfaceTokens.Light).navigationBarColor)
        assertEquals(Argb.BLACK, SystemBarsSpec.of(SurfaceTokens.Amoled).navigationBarColor)
    }

    @Test
    fun `the window shows the page color`() {
        assertEquals(SurfaceTokens.Dark.background, SystemBarsSpec.of(SurfaceTokens.Dark).windowBackground)
        assertEquals(SurfaceTokens.Light.background, SystemBarsSpec.of(SurfaceTokens.Light).windowBackground)
        assertEquals(Argb.BLACK, SystemBarsSpec.of(SurfaceTokens.Amoled).windowBackground)
    }

    @Test
    fun `equal surfaces give equal specs so the bars are not set again`() {
        assertEquals(SystemBarsSpec.of(SurfaceTokens.Dark), SystemBarsSpec.of(SurfaceTokens.Dark.copy()))
    }
}
