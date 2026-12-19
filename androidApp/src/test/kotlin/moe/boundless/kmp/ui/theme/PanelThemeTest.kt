package moe.boundless.kmp.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.GlassTier
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.core.model.design.TextColor
import moe.boundless.core.model.design.TextRole
import moe.boundless.core.model.design.UiFont
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** What the panel theme carries beside Material, for Normal and Liquid Glass on the three surfaces. */
class PanelThemeTest {
    private fun theme(
        finish: ChromeFinish = ChromeFinish.Flat,
        mode: AppearanceMode = AppearanceMode.Dark,
        accent: String = AccentPalettes.DEFAULT_ID,
    ) = PanelTheme(PreviewLooks.of(finish, mode, accent))

    @Test
    fun `the default theme is dark with the default accent and painted glass`() {
        val t = PanelTheme.Default
        assertEquals(ResolvedLook.Default, t.look)
        assertTrue(t.isDark)
        assertTrue(t.isGlass)
        assertEquals(GlassTier.Painted, t.tier)
        assertTrue(t.ambient)
        assertEquals(0xFF0A0B11.toInt(), t.background.toArgb())
        assertEquals(0xFF4B3AED.toInt(), t.accent.tint.toArgb())
        assertSame(PanelTheme.Default, PanelTheme.Default)
    }

    @Test
    fun `the surface colors are the tokens`() {
        val dark = theme()
        assertEquals(0xFF14161F.toInt(), dark.surfaceSolid.toArgb())
        assertEquals(0xFFE9EBF5.toInt(), dark.text.toArgb())
        assertEquals(0xFF868DA5.toInt(), dark.textMuted.toArgb())
        assertEquals(0x17FFFFFF, dark.border.toArgb())
        assertEquals(0x29FFFFFF, dark.borderStrong.toArgb())
        assertEquals(0x14FFFFFF, dark.rim.toArgb())
        val light = theme(mode = AppearanceMode.Light)
        assertEquals(0xFFF3F3FA.toInt(), light.background.toArgb())
        assertEquals(0x21241D57, light.border.toArgb())
        assertEquals(0xB3FFFFFF.toInt(), light.rim.toArgb())
        assertEquals(0xFF000000.toInt(), theme(mode = AppearanceMode.Amoled).background.toArgb())
    }

    @Test
    fun `normal and liquid glass choose the tier the shapes and the metrics`() {
        val normal = theme()
        assertEquals(GlassTier.Flat, normal.tier)
        assertEquals(PanelShapes(liquidGlass = false).card, normal.shapes.card)
        assertEquals(28.dp, normal.iconMark)
        assertEquals(4.dp, normal.iconMarkRadius)
        assertEquals(12.dp, normal.iconLabelGap)
        assertEquals(1.dp, normal.dividerWidth)
        assertEquals(normal.border, normal.dividerColor)
        val glass = theme(finish = ChromeFinish.Glass)
        assertEquals(GlassTier.Painted, glass.tier)
        assertTrue(glass.isGlass)
        assertTrue(glass.ambient)
        assertEquals(PanelShapes(liquidGlass = true).card, glass.shapes.card)
        assertEquals(30.dp, glass.iconMark)
        assertEquals(10.dp, glass.iconMarkRadius)
        assertEquals(13.dp, glass.iconLabelGap)
        assertEquals(0.5.dp, glass.dividerWidth)
        assertEquals(0x1AFFFFFF, glass.dividerColor.toArgb())
        assertEquals(0x1A000000, theme(finish = ChromeFinish.Glass, mode = AppearanceMode.Light).dividerColor.toArgb())
    }

    @Test
    fun `the settings row padding is 14 by 12 in normal and 16 by 13 in liquid glass`() {
        val ltr = LayoutDirection.Ltr
        val normal = theme().settingsRowPadding
        assertEquals(14.dp, normal.calculateLeftPadding(ltr))
        assertEquals(12.dp, normal.calculateTopPadding())
        val glass = theme(finish = ChromeFinish.Glass).settingsRowPadding
        assertEquals(16.dp, glass.calculateLeftPadding(ltr))
        assertEquals(13.dp, glass.calculateTopPadding())
    }

    @Test
    fun `the accent carries the stops and the ink`() {
        val a = theme().accent
        assertEquals(4, a.brand.size)
        assertEquals(2, a.stops.size)
        assertEquals(listOf(0xFF4B3AED.toInt(), 0xFF17AACB.toInt()), a.stops.map { it.toArgb() })
        assertEquals(Argb.WHITE, a.onAccent.toArgb())
        assertEquals(a.ink, theme().accentInk)
    }

    @Test
    fun `onAccent is the ink of the look, white on dark glass and the near black where white would not read`() {
        assertEquals(Argb.WHITE, theme(ChromeFinish.Glass, AppearanceMode.Dark, "nova").accent.onAccent.toArgb())
        assertEquals(AccentPalettes.darkInk, theme(ChromeFinish.Glass, AppearanceMode.Light, "nova").accent.onAccent.toArgb())
        assertEquals(AccentPalettes.darkInk, theme(ChromeFinish.Flat, AppearanceMode.Dark, "mint").accent.onAccent.toArgb())
        assertEquals(Argb.WHITE, theme(ChromeFinish.Flat, AppearanceMode.Dark, "boundless").accent.onAccent.toArgb())
    }

    @Test
    fun `the accent ink reads at 4 point 5 on the page for every accent on every surface`() {
        for (palette in AccentPalettes.all) {
            for (mode in listOf(AppearanceMode.Dark, AppearanceMode.Light, AppearanceMode.Amoled)) {
                val t = theme(mode = mode, accent = palette.id)
                assertTrue(Argb.contrast(t.accentInk.toArgb(), t.background.toArgb()) >= Argb.TEXT_CONTRAST, "${palette.id} $mode")
            }
        }
    }

    @Test
    fun `a text role finds its color`() {
        val t = theme()
        assertEquals(t.text, t.colorOf(TextRole.Title.color))
        assertEquals(t.textMuted, t.colorOf(TextRole.Body.color))
        assertEquals(t.accent.onAccent, t.colorOf(TextRole.Ui.color))
        assertEquals(t.accentInk, t.colorOf(TextRole.Caps.color))
        assertEquals(Color.Unspecified, t.colorOf(TextRole.Badge.color))
        assertEquals(Color.Red, t.colorOf(TextColor.Tone, tone = Color.Red))
    }

    @Test
    fun `the interface font decides the face of every role`() {
        val bricolage = PanelTheme(PreviewLooks.of(ChromeFinish.Flat, AppearanceMode.Dark))
        assertEquals(PanelFonts.bricolage, bricolage.typography.style(TextRole.Body).fontFamily)
        val system = PanelTheme(PreviewLooks.of(ChromeFinish.Flat, AppearanceMode.Dark).copy(uiFont = UiFont.System))
        assertEquals(FontFamily.Default, system.typography.style(TextRole.Body).fontFamily)
    }

    @Test
    fun `the system bars follow the surface`() {
        assertFalse(theme().systemBars.darkIcons)
        assertTrue(theme(mode = AppearanceMode.Light).systemBars.darkIcons)
        assertEquals(Argb.BLACK, theme(mode = AppearanceMode.Amoled).systemBars.navigationBarColor)
    }
}
