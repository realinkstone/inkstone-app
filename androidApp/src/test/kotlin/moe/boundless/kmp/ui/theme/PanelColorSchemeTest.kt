package moe.boundless.kmp.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.StatusTones
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The table of design 4.1: every role of the M3 scheme from the tokens, on three surfaces and three accents. */
class PanelColorSchemeTest {
    private fun scheme(
        mode: AppearanceMode,
        accent: String = AccentPalettes.DEFAULT_ID,
        finish: ChromeFinish = ChromeFinish.Flat,
    ): ColorScheme = PanelColorScheme.of(PreviewLooks.of(finish, mode, accent))

    private fun argb(color: Color): Int = color.toArgb()

    @Test
    fun `dark with the default accent`() {
        val s = scheme(AppearanceMode.Dark)
        assertEquals(0xFF0A0B11.toInt(), argb(s.background))
        assertEquals(0xFF0A0B11.toInt(), argb(s.surface))
        assertEquals(0xFFE9EBF5.toInt(), argb(s.onBackground))
        assertEquals(0xFFE9EBF5.toInt(), argb(s.onSurface))
        assertEquals(0xFF868DA5.toInt(), argb(s.onSurfaceVariant))
        assertEquals(0xFF4B3AED.toInt(), argb(s.primary))
        assertEquals(Argb.WHITE, argb(s.onPrimary))
        assertEquals(0xFF4B3AED.toInt(), argb(s.inversePrimary))
        assertEquals(0xFF201E4C.toInt(), argb(s.primaryContainer))
        assertEquals(0xFF1C1B3C.toInt(), argb(s.secondaryContainer))
        assertEquals(0xFF17AACB.toInt(), argb(s.tertiary))
        assertEquals(0xFF0F1018.toInt(), argb(s.surfaceContainerLowest))
        assertEquals(0xFF14161F.toInt(), argb(s.surfaceContainerLow))
        assertEquals(0xFF14161F.toInt(), argb(s.surfaceContainer))
        assertEquals(0xFF1C1E27.toInt(), argb(s.surfaceContainerHigh))
        assertEquals(0xFF252730.toInt(), argb(s.surfaceContainerHighest))
        assertEquals(0xFF313237.toInt(), argb(s.outline))
        assertEquals(0xFF202126.toInt(), argb(s.outlineVariant))
        assertEquals(StatusTones.DANGER_RED, argb(s.error))
        assertEquals(0xFF45252D.toInt(), argb(s.errorContainer))
        assertEquals(Argb.BLACK, argb(s.scrim))
    }

    @Test
    fun `light with the default accent`() {
        val s = scheme(AppearanceMode.Light)
        assertEquals(0xFFF3F3FA.toInt(), argb(s.background))
        assertEquals(0xFF14161F.toInt(), argb(s.onSurface))
        assertEquals(0xFF5B5F72.toInt(), argb(s.onSurfaceVariant))
        assertEquals(0xFF4B3AED.toInt(), argb(s.primary))
        assertEquals(0xFFD7D4FB.toInt(), argb(s.primaryContainer))
        assertEquals(0xFFE6E3FC.toInt(), argb(s.secondaryContainer))
        assertEquals(0xFFF9F9FD.toInt(), argb(s.surfaceContainerLowest))
        assertEquals(0xFFFFFFFF.toInt(), argb(s.surfaceContainer))
        assertEquals(0xFFF6F6F6.toInt(), argb(s.surfaceContainerHigh))
        assertEquals(0xFFEDEDED.toInt(), argb(s.surfaceContainerHighest))
        assertEquals(0xFFC6C4D6.toInt(), argb(s.outline))
        assertEquals(0xFFD8D7E5.toInt(), argb(s.outlineVariant))
        assertEquals(0xFFFCDBDC.toInt(), argb(s.errorContainer))
    }

    @Test
    fun `amoled has a black page and the raised card`() {
        val s = scheme(AppearanceMode.Amoled)
        assertEquals(Argb.BLACK, argb(s.background))
        assertEquals(Argb.BLACK, argb(s.surface))
        assertEquals(0xFF0D0F18.toInt(), argb(s.surfaceContainer))
        assertEquals(0xFF07080C.toInt(), argb(s.surfaceContainerLowest))
        assertEquals(0xFF161821.toInt(), argb(s.surfaceContainerHigh))
        assertEquals(0xFF1E2029.toInt(), argb(s.surfaceContainerHighest))
        assertEquals(0xFF292929.toInt(), argb(s.outline))
        assertEquals(0xFF171717.toInt(), argb(s.outlineVariant))
        assertEquals(0xFF1B1847.toInt(), argb(s.primaryContainer))
        assertEquals(Argb.BLACK, argb(s.inverseOnSurface))
    }

    @Test
    fun `nova tints its containers over the card`() {
        val dark = scheme(AppearanceMode.Dark, "nova")
        assertEquals(0xFFE8732A.toInt(), argb(dark.primary))
        assertEquals(Argb.WHITE, argb(dark.onPrimary))
        assertEquals(0xFF432A21.toInt(), argb(dark.primaryContainer))
        assertEquals(0xFF322321.toInt(), argb(dark.secondaryContainer))
        assertEquals(0xFFFFC66D.toInt(), argb(dark.tertiary))
        val light = scheme(AppearanceMode.Light, "nova")
        assertEquals(0xFFFAE0D0.toInt(), argb(light.primaryContainer))
        assertEquals(0xFFFCEBE1.toInt(), argb(light.secondaryContainer))
        val amoled = scheme(AppearanceMode.Amoled, "nova")
        assertEquals(0xFF3D251C.toInt(), argb(amoled.primaryContainer))
        assertEquals(0xFF2C1D1B.toInt(), argb(amoled.secondaryContainer))
    }

    @Test
    fun `mono flips with the surface and the reader chrome reads the other tint`() {
        val dark = scheme(AppearanceMode.Dark, AccentPalettes.MONOCHROME_ID)
        assertEquals(0xFFE6E6EB.toInt(), argb(dark.primary))
        assertEquals(0xFF0B0B0F.toInt(), argb(dark.onPrimary))
        assertEquals(0xFF2A2A31.toInt(), argb(dark.inversePrimary))
        assertEquals(0xFFCFCFD7.toInt(), argb(dark.tertiary))
        assertEquals(0xFF42444C.toInt(), argb(dark.primaryContainer))
        val light = scheme(AppearanceMode.Light, AccentPalettes.MONOCHROME_ID)
        assertEquals(0xFF2A2A31.toInt(), argb(light.primary))
        assertEquals(Argb.WHITE, argb(light.onPrimary))
        assertEquals(0xFFE6E6EB.toInt(), argb(light.inversePrimary))
        assertEquals(0xFF383840.toInt(), argb(light.tertiary))
        assertEquals(0xFFD0D0D2.toInt(), argb(light.primaryContainer))
        val amoled = scheme(AppearanceMode.Amoled, AccentPalettes.MONOCHROME_ID)
        assertEquals(0xFFE6E6EB.toInt(), argb(amoled.primary))
        assertEquals(0xFF2A2A31.toInt(), argb(amoled.inversePrimary))
    }

    @Test
    fun `an accent that does not flip has the same inverse primary as primary`() {
        for (accent in listOf(AccentPalettes.DEFAULT_ID, "nova", "mint", "bone")) {
            for (mode in listOf(AppearanceMode.Dark, AppearanceMode.Light, AppearanceMode.Amoled)) {
                val s = scheme(mode, accent)
                assertEquals(argb(s.primary), argb(s.inversePrimary), "$accent $mode")
            }
        }
    }

    @Test
    fun `text reads at 4 point 5 on the page and the card in every look`() {
        for (accent in listOf(AccentPalettes.DEFAULT_ID, "nova", AccentPalettes.MONOCHROME_ID)) {
            for (mode in listOf(AppearanceMode.Dark, AppearanceMode.Light, AppearanceMode.Amoled)) {
                val s = scheme(mode, accent)
                val where = "$accent $mode"
                for (ground in listOf(s.background, s.surface, s.surfaceContainer)) {
                    assertTrue(Argb.contrast(argb(s.onSurface), argb(ground)) >= Argb.TEXT_CONTRAST, "text on $where")
                    assertTrue(Argb.contrast(argb(s.onSurfaceVariant), argb(ground)) >= Argb.TEXT_CONTRAST, "muted on $where")
                }
                assertTrue(Argb.contrast(argb(s.onPrimaryContainer), argb(s.background)) >= Argb.TEXT_CONTRAST, "ink on $where")
                assertTrue(Argb.contrast(argb(s.onSecondaryContainer), argb(s.background)) >= Argb.TEXT_CONTRAST, "nav ink on $where")
            }
        }
    }

    @Test
    fun `liquid glass changes no color`() {
        for (mode in listOf(AppearanceMode.Dark, AppearanceMode.Light, AppearanceMode.Amoled)) {
            assertEquals(scheme(mode).toString(), scheme(mode, finish = ChromeFinish.Glass).toString(), "$mode")
        }
    }

    @Test
    fun `the three surfaces give three different pages`() {
        val pages = listOf(AppearanceMode.Dark, AppearanceMode.Light, AppearanceMode.Amoled).map { argb(scheme(it).background) }
        assertEquals(3, pages.toSet().size)
        assertNotEquals(pages[0], pages[2])
    }
}
