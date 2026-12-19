package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.GlassRecipe
import moe.boundless.core.model.design.LookEnvironment
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.design.LookResolver
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.PreviewLooks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The recipes behind the buttons, the fills and the pills. */
class ButtonsAndPillsTest {
    private val flat = PreviewLooks.of(ChromeFinish.Flat, AppearanceMode.Dark)
    private val glass = PreviewLooks.of(ChromeFinish.Glass, AppearanceMode.Dark)

    @Test
    fun `a disabled glass button dims through visibility 0_45 and its content to half`() {
        assertEquals(0.45f, GradientButtons.fillVisibility(liquidGlass = true, enabled = false))
        assertEquals(1f, GradientButtons.fillVisibility(liquidGlass = true, enabled = true))
        assertEquals(0.5f, GradientButtons.contentAlpha(enabled = false))
        assertEquals(1f, GradientButtons.contentAlpha(enabled = true))
    }

    @Test
    fun `a disabled normal button fades its gradient to half`() {
        assertEquals(0.5f, GradientButtons.fillVisibility(liquidGlass = false, enabled = false))
        assertEquals(1f, GradientButtons.fillVisibility(liquidGlass = false, enabled = true))
    }

    @Test
    fun `a dark halo is for light ink on glass only`() {
        assertTrue(GradientButtons.needsHalo(liquidGlass = true, ink = Argb.WHITE))
        assertFalse(GradientButtons.needsHalo(liquidGlass = true, ink = AccentPalettes.darkInk))
        assertFalse(GradientButtons.needsHalo(liquidGlass = false, ink = Argb.WHITE))
    }

    @Test
    fun `the faded button spec scales the fill and keeps the glass radius`() {
        val full = GlassFills.spec(glass, PanelRadius.Button)
        val faded = GlassFills.spec(glass, PanelRadius.Button, visibility = GlassFills.DISABLED_VISIBILITY.toDouble())
        assertEquals(Argb.alpha(full.fill) * 0.45, Argb.alpha(faded.fill).toDouble(), 1.0)
        assertEquals(20f, faded.radiusDp)
    }

    @Test
    fun `a glass fill takes its accent or stays neutral`() {
        val accent = GlassFills.spec(glass, PanelRadius.Pill, accent = AccentPalettes.nova)
        assertEquals(GlassRecipe.washColors(AccentPalettes.nova, 0.70), accent.wash)
        val neutral = GlassFills.spec(glass, PanelRadius.Pill, accent = AccentPalettes.nova, neutral = true)
        assertEquals(GlassRecipe.washColors(glass.accent, 0.10), neutral.wash, "neutral washes with the look accent")
        val own = GlassFills.spec(glass, PanelRadius.Pill)
        assertEquals(GlassRecipe.washColors(glass.accent, 0.70), own.wash)
    }

    @Test
    fun `a normal fill is the accent gradient or the quiet card`() {
        val accent = GlassFills.spec(flat, PanelRadius.Pill)
        assertEquals(flat.accent.accent, accent.fillGradient)
        assertTrue(accent.wash.isEmpty() && accent.rim.isEmpty())
        val neutral = GlassFills.spec(flat, PanelRadius.Pill, neutral = true)
        assertEquals(flat.surface.surfaceSolid, neutral.fill)
        assertEquals(flat.surface.border, neutral.hairline)
        assertTrue(neutral.fillGradient.isEmpty())
    }

    @Test
    fun `an oval fill and a dim reach the spec`() {
        val spec = GlassFills.spec(glass, PanelRadius.Pill, oval = true, dim = 0.3)
        assertTrue(spec.oval)
        assertEquals(Argb.withAlpha(Argb.BLACK, 0.3), spec.dim)
    }

    @Test
    fun `the ink on an accent fill is onAccent flat and the wash ink on glass`() {
        assertEquals(flat.accent.onAccent, GlassFills.ink(flat))
        assertEquals(Argb.WHITE, GlassFills.ink(glass))
        val mono = PreviewLooks.of(ChromeFinish.Glass, AppearanceMode.Dark, AccentPalettes.MONOCHROME_ID)
        assertEquals(AccentPalettes.darkInk, GlassFills.ink(mono), "silver glass takes the dark ink")
        val flatMono = PreviewLooks.of(ChromeFinish.Flat, AppearanceMode.Dark, AccentPalettes.MONOCHROME_ID)
        assertEquals(flatMono.accent.onAccent, GlassFills.ink(flatMono))
    }

    @Test
    fun `a selected thumb reads at 3 in the middle of its gradient for every accent, on glass and flat, light and dark`() {
        for (finish in listOf(ChromeFinish.Glass, ChromeFinish.Flat)) {
            for (mode in listOf(AppearanceMode.Dark, AppearanceMode.Light)) {
                for (palette in AccentPalettes.all) {
                    val look = PreviewLooks.of(finish, mode, palette.id)
                    val accent = look.accent
                    val middle = Argb.lerp(accent.tint, accent.accent.last(), 0.5)
                    val ink = GlassFills.selectionInk(look)
                    if (finish == ChromeFinish.Glass) {
                        assertTrue(Argb.contrast(ink, middle) >= AccentPalettes.FILL_INK_CONTRAST, "${palette.displayName} $mode")
                    } else {
                        assertEquals(GlassFills.ink(look), ink, "${palette.displayName} $mode flat")
                    }
                }
            }
        }
    }

    @Test
    fun `increase contrast picks the legible ink on the fill`() {
        val look =
            LookResolver.resolve(
                AppearanceSettings(finish = ChromeFinish.Flat, accentId = AccentPalettes.DEFAULT_ID),
                LookEnvironment(platform = LookPlatform.Android, highContrast = true),
            )
        assertTrue(look.highContrast)
        val ink = GlassFills.ink(look)
        val middle = Argb.lerp(look.accent.accent.first(), look.accent.accent.last(), 0.5)
        assertEquals(Argb.moreLegible(middle, Argb.WHITE, AccentPalettes.darkInk), ink)
    }

    @Test
    fun `the secondary button has 20 by 14 padding or 12 by 7 dense`() {
        assertEquals(PaddingValues(horizontal = 20.dp, vertical = 14.dp), SecondaryTextButtons.padding)
        assertEquals(PaddingValues(horizontal = 12.dp, vertical = 7.dp), SecondaryTextButtons.densePadding)
        assertEquals(18, SecondaryTextButtons.iconDp(dense = false))
        assertEquals(14, SecondaryTextButtons.iconDp(dense = true))
        assertEquals(8, SecondaryTextButtons.gapDp(dense = false))
        assertEquals(6, SecondaryTextButtons.gapDp(dense = true))
        assertEquals(13.0, SecondaryTextButtons.DENSE_SIZE)
    }

    @Test
    fun `an unselected pill in normal has no gradient`() {
        assertNull(GlassFills.spec(flat, PanelRadius.Pill, neutral = true).fillGradient.firstOrNull())
    }

    @Test
    fun `in a compact bar only the pill in front is full and a round pill is 40 dp`() {
        assertTrue(FilterPills.isRound(selected = false))
        assertFalse(FilterPills.isRound(selected = true))
        assertFalse(FilterPills.isRound(selected = false, compact = false))
        assertEquals(40, FilterPills.ROUND_DP)
    }
}
