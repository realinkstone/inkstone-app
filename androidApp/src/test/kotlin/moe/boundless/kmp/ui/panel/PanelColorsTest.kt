package moe.boundless.kmp.ui.panel

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.GlassRecipe
import moe.boundless.kmp.ui.theme.PanelTheme
import moe.boundless.kmp.ui.theme.PreviewLooks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** Which colors retheme the native controls, in the six looks. */
class PanelColorsTest {
    private fun theme(
        finish: ChromeFinish,
        mode: AppearanceMode = AppearanceMode.Dark,
    ) = PanelTheme(PreviewLooks.of(finish, mode))

    @Test
    fun `a normal switch is the accent track with on accent ink and a quiet off track`() {
        val t = theme(ChromeFinish.Flat)
        val p = PanelColors.switchPalette(t)
        assertEquals(t.accent.tint, p.checkedTrack)
        assertEquals(t.accent.onAccent, p.checkedThumb)
        assertEquals(Color(0xFFB9BDCC), p.uncheckedThumb)
        assertEquals(0x1FFFFFFF, p.uncheckedTrack.toArgb(), "white at 12 percent on dark")
        assertEquals(Color.Transparent, p.uncheckedBorder)
    }

    @Test
    fun `a normal switch on light uses black ink for the off track`() {
        val p = PanelColors.switchPalette(theme(ChromeFinish.Flat, AppearanceMode.Light))
        assertEquals(0x1F000000, p.uncheckedTrack.toArgb())
    }

    @Test
    fun `a glass switch has an etched off track with an outline`() {
        val t = theme(ChromeFinish.Glass)
        val p = PanelColors.switchPalette(t)
        assertEquals(Color(t.look.surface.glassInk(0.10)), p.uncheckedTrack)
        assertEquals(Color(t.look.surface.glassInk(0.16)), p.uncheckedBorder)
        assertEquals(Color(0xFFE9EAF0), p.uncheckedThumb)
        assertEquals(t.accent.tint, p.checkedTrack)
    }

    @Test
    fun `a normal slider is the accent and a hairline track`() {
        val t = theme(ChromeFinish.Flat)
        val p = PanelColors.sliderPalette(t)
        assertEquals(t.accent.tint, p.thumb)
        assertEquals(t.accent.tint, p.activeTrack)
        assertEquals(t.border, p.inactiveTrack)
    }

    @Test
    fun `a glass slider has a white thumb and a glass ink track`() {
        val t = theme(ChromeFinish.Glass)
        val p = PanelColors.sliderPalette(t)
        assertEquals(Color.White, p.thumb)
        assertEquals(t.accent.tint, p.activeTrack)
        assertEquals(Color(t.look.surface.glassInk(0.14)), p.inactiveTrack)
    }

    @Test
    fun `a field is the card color with a hairline and an accent ink focus`() {
        val t = theme(ChromeFinish.Flat)
        val p = PanelColors.fieldPalette(t)
        assertEquals(t.surfaceSolid, p.container)
        assertEquals(t.border, p.outline)
        assertEquals(t.accentInk, p.focus)
        assertEquals(t.text, p.text)
        assertEquals(t.textMuted, p.muted)
        assertEquals(t.colorScheme.error, p.error)
    }

    @Test
    fun `a glass field is a faint ink fill`() {
        val t = theme(ChromeFinish.Glass, AppearanceMode.Light)
        val p = PanelColors.fieldPalette(t)
        assertEquals(Color(t.look.surface.glassInk(0.06)), p.container)
        assertEquals(Color(t.look.surface.glassInk(0.12)), p.outline)
    }

    @Test
    fun `the top bar is clear with muted icons and the title in the text ink`() {
        val t = theme(ChromeFinish.Flat)
        val p = PanelColors.barPalette(t)
        assertEquals(Color.Transparent, p.container)
        assertEquals(t.background, p.scrolledContainer)
        assertEquals(t.text, p.title)
        assertEquals(t.textMuted, p.icon)
    }

    @Test
    fun `a glass top bar lets the backdrop show through when scrolled`() {
        val t = theme(ChromeFinish.Glass)
        assertEquals(t.background.copy(alpha = 0.88f), PanelColors.barPalette(t).scrolledContainer)
    }

    @Test
    fun `the navigation bar uses the secondary container indicator and the accent ink`() {
        val t = theme(ChromeFinish.Flat)
        val p = PanelColors.navigationPalette(t)
        assertEquals(t.surfaceSolid, p.container)
        assertEquals(t.colorScheme.secondaryContainer, p.indicator)
        assertEquals(t.accentInk, p.selected)
        assertEquals(t.textMuted, p.idle)
    }

    @Test
    fun `the glass navigation bar is as dense as a pane`() {
        val t = theme(ChromeFinish.Glass)
        val container = PanelColors.navigationPalette(t).container
        assertEquals(t.surfaceSolid.copy(alpha = GlassRecipe.paintedAlpha(16.0).toFloat()), container)
        assertNotEquals(t.surfaceSolid, container)
    }

    @Test
    fun `disabled controls fade to 0_4`() {
        assertEquals(0.4f, PanelColors.DISABLED_ALPHA)
    }
}
