package moe.boundless.kmp.ui.panel

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.Metrics
import moe.boundless.kmp.ui.theme.PanelTheme
import moe.boundless.kmp.ui.theme.PreviewLooks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The rules and numbers of the settings rows, the eyebrow, the menu row, the icon mark and the swatch row. */
class SettingsKitTest {
    private fun theme(
        finish: ChromeFinish = ChromeFinish.Flat,
        mode: AppearanceMode = AppearanceMode.Dark,
    ) = PanelTheme(PreviewLooks.of(finish, mode))

    private fun alphaOf(color: Int): Double = Argb.alpha(color) / 255.0

    @Test
    fun `an eyebrow with an info button drops its bottom space for the button height`() {
        assertEquals(10, SectionEyebrows.bottomPaddingDp(hasInfo = false))
        assertEquals(0, SectionEyebrows.bottomPaddingDp(hasInfo = true))
    }

    @Test
    fun `an eyebrow is set in capitals`() {
        assertEquals("LIBRARY UPDATES", SectionEyebrows.text("Library updates"))
    }

    @Test
    fun `a selected row wins the label ink then a destructive one then a custom color`() {
        assertEquals(RowInk.OnAccent, SettingsRows.labelInk(selected = true, destructive = true, custom = true))
        assertEquals(RowInk.Danger, SettingsRows.labelInk(selected = false, destructive = true, custom = true))
        assertEquals(RowInk.Custom, SettingsRows.labelInk(selected = false, destructive = false, custom = true))
        assertEquals(RowInk.Text, SettingsRows.labelInk(selected = false, destructive = false, custom = false))
    }

    @Test
    fun `normal draws a divider under every row but the last and glass skips the selected row too`() {
        assertTrue(SettingsRows.showsDivider(liquidGlass = false, isLast = false, selected = false))
        assertTrue(SettingsRows.showsDivider(liquidGlass = false, isLast = false, selected = true))
        assertFalse(SettingsRows.showsDivider(liquidGlass = false, isLast = true, selected = false))
        assertTrue(SettingsRows.showsDivider(liquidGlass = true, isLast = false, selected = false))
        assertFalse(SettingsRows.showsDivider(liquidGlass = true, isLast = false, selected = true))
        assertFalse(SettingsRows.showsDivider(liquidGlass = true, isLast = true, selected = false))
    }

    @Test
    fun `the glass divider starts past the icon mark and normal runs full width`() {
        assertEquals(0f, SettingsRows.dividerInsetDp(liquidGlass = false, hasIcon = true))
        assertEquals(0f, SettingsRows.dividerInsetDp(liquidGlass = false, hasIcon = false))
        assertEquals(16f, SettingsRows.dividerInsetDp(liquidGlass = true, hasIcon = false))
        assertEquals(16f + 30f + 13f, SettingsRows.dividerInsetDp(liquidGlass = true, hasIcon = true))
    }

    @Test
    fun `the row second line sits 2 dp under the label in normal and 3 in glass`() {
        assertEquals(2, SettingsRows.subtitleTopDp(liquidGlass = false))
        assertEquals(3, SettingsRows.subtitleTopDp(liquidGlass = true))
    }

    @Test
    fun `a badge in the accent tint takes the accent ink and any other badge takes white`() {
        val accent = AccentPalettes.boundless
        assertEquals(accent.onAccent, SettingsRows.badgeInk(accent.tint, accent.tint, accent.onAccent))
        assertEquals(Argb.WHITE, SettingsRows.badgeInk(0xFFD62828.toInt(), accent.tint, accent.onAccent))
    }

    @Test
    fun `the destructive ink reads at 4_5 on the page and on the card in all six looks`() {
        for (cell in PreviewLooks.all) {
            val surface = cell.look.surface
            val ink = SettingsRows.dangerInk(surface)
            assertTrue(Argb.contrast(ink, surface.background) >= Argb.TEXT_CONTRAST, "${cell.name} on the page")
            assertTrue(Argb.contrast(ink, surface.surfaceSolid) >= Argb.TEXT_CONTRAST, "${cell.name} on the card")
        }
    }

    @Test
    fun `the danger red is kept where it already reads`() {
        val dark = PreviewLooks.of(ChromeFinish.Flat, AppearanceMode.Dark).surface
        assertEquals(0xFFF1595E.toInt(), SettingsRows.dangerInk(dark))
    }

    @Test
    fun `a selected row draws everything in the accent ink and fades its second line and chevron`() {
        val t = theme()
        val inks = SettingsRows.inks(t, selected = true, destructive = false, custom = Color.Unspecified)
        val ink = Color(t.look.accent.onAccent)
        assertEquals(ink.toArgb(), inks.label.toArgb())
        assertEquals(0.82, inks.subtitle.alpha.toDouble(), 0.01)
        assertEquals(0.70, inks.chevron.alpha.toDouble(), 0.01)
    }

    @Test
    fun `an idle row uses the text ink and the muted ink`() {
        val t = theme()
        val inks = SettingsRows.inks(t, selected = false, destructive = false, custom = Color.Unspecified)
        assertEquals(t.text, inks.label)
        assertEquals(t.textMuted, inks.subtitle)
        assertEquals(t.textMuted, inks.chevron)
    }

    @Test
    fun `a custom label color wins over the text ink`() {
        val t = theme()
        val inks = SettingsRows.inks(t, selected = false, destructive = false, custom = Color.Red)
        assertEquals(Color.Red, inks.label)
    }

    @Test
    fun `a row is a full 48 dp touch target`() {
        assertEquals(48, SettingsRows.MIN_HEIGHT_DP)
    }

    @Test
    fun `the menu row caps its value at 0_48 of the screen and 2 lines`() {
        assertEquals(0.48f, SettingsMenuRows.VALUE_MAX_WIDTH_FRACTION)
        assertEquals(2, SettingsMenuRows.VALUE_MAX_LINES)
        assertEquals(800 * 0.48f, SettingsMenuRows.valueMaxWidthDp(800))
        assertEquals(360 * 0.48f, SettingsMenuRows.valueMaxWidthDp(360), 0.001f)
    }

    @Test
    fun `the icon mark is the 30 dp square at radius 10 with a 16 dp glyph`() {
        assertEquals(Metrics.iconMark(true).toFloat(), SettingsIconMarks.DESIGN_DP)
        assertEquals(Metrics.iconMarkRadius(true).toFloat(), SettingsIconMarks.RADIUS_DP)
        assertEquals(Metrics.ICON_GLYPH.toFloat(), SettingsIconMarks.GLYPH_DP)
    }

    @Test
    fun `the mark rim is shadowed above and lit below`() {
        val color = 0xFF4B3AED.toInt()
        val dark = SettingsIconMarks.palette(color, dark = true)
        assertEquals(Argb.BLACK and 0x00FFFFFF, dark.rimTop and 0x00FFFFFF)
        assertEquals(0.55, alphaOf(dark.rimTop), 0.005)
        assertEquals(Argb.WHITE and 0x00FFFFFF, dark.rimBottom and 0x00FFFFFF)
        assertEquals(0.16, alphaOf(dark.rimBottom), 0.005)
        val light = SettingsIconMarks.palette(color, dark = false)
        assertEquals(0.16, alphaOf(light.rimTop), 0.005)
        assertEquals(0.90, alphaOf(light.rimBottom), 0.005)
    }

    @Test
    fun `the mark core is the color over black on dark and a faint wash on light`() {
        val color = 0xFF12A37E.toInt()
        val dark = SettingsIconMarks.palette(color, dark = true)
        assertEquals(color and 0x00FFFFFF, dark.coreCenter and 0x00FFFFFF)
        assertEquals(0.26, alphaOf(dark.coreCenter), 0.005)
        assertEquals(Argb.BLACK and 0x00FFFFFF, dark.coreEdge and 0x00FFFFFF)
        assertEquals(0.32, alphaOf(dark.coreEdge), 0.005)
        val light = SettingsIconMarks.palette(color, dark = false)
        assertEquals(0.16, alphaOf(light.coreCenter), 0.005)
        assertEquals(0.04, alphaOf(light.coreEdge), 0.005)
    }

    @Test
    fun `the glyph runs from a lighter shade to the color on dark and the other way on light`() {
        val color = 0xFF4B3AED.toInt()
        val base = Argb.toHsl(color).lightness
        val dark = SettingsIconMarks.palette(color, dark = true)
        assertEquals(color, dark.glyphEnd)
        assertEquals(base + 0.22, Argb.toHsl(dark.glyphStart).lightness, 0.01)
        val light = SettingsIconMarks.palette(color, dark = false)
        assertEquals(color, light.glyphStart)
        assertEquals(base - 0.14, Argb.toHsl(light.glyphEnd).lightness, 0.01)
        assertNotEquals(dark.glyphStart, dark.glyphEnd)
    }

    @Test
    fun `the lit glyph stop never passes a lightness of 0_9`() {
        val nearWhite = 0xFFF2F2FA.toInt()
        val dark = SettingsIconMarks.palette(nearWhite, dark = true)
        assertEquals(0.9, Argb.toHsl(dark.glyphStart).lightness, 0.01)
    }

    @Test
    fun `swatches are 36 dp in normal and 44 in glass with their own spacing`() {
        assertEquals(36, SwatchRows.swatchDp(liquidGlass = false))
        assertEquals(44, SwatchRows.swatchDp(liquidGlass = true))
        assertEquals(58, SwatchRows.slotDp(liquidGlass = false))
        assertEquals(62, SwatchRows.slotDp(liquidGlass = true))
        assertEquals(18, SwatchRows.spacingDp(liquidGlass = false))
        assertEquals(14, SwatchRows.spacingDp(liquidGlass = true))
        assertEquals(12, SwatchRows.runDp(liquidGlass = false))
        assertEquals(14, SwatchRows.runDp(liquidGlass = true))
    }

    @Test
    fun `a chosen normal swatch has a 2 dp border and others 1`() {
        assertEquals(2f, SwatchRows.flatBorderDp(chosen = true))
        assertEquals(1f, SwatchRows.flatBorderDp(chosen = false))
    }

    @Test
    fun `the check is black on a light swatch and white on a dark one`() {
        assertEquals(Argb.BLACK, SwatchRows.checkInk(0xFFE6E6EB.toInt()))
        assertEquals(Argb.WHITE, SwatchRows.checkInk(0xFF241D57.toInt()))
    }
}
