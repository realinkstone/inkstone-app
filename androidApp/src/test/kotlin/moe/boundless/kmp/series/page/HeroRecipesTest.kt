package moe.boundless.kmp.series.page

import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.SurfaceTokens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The numbers of the series hero from `installed_source_series_screen.dart` and design 7.3. */
class HeroRecipesTest {
    @Test
    fun `the poster is 110 wide in Normal and 120 in Liquid Glass`() {
        assertEquals(110, HeroRecipes.coverWidthDp(liquidGlass = false))
        assertEquals(120, HeroRecipes.coverWidthDp(liquidGlass = true))
        assertEquals(14, HeroRecipes.coverGapDp(liquidGlass = false))
        assertEquals(16, HeroRecipes.coverGapDp(liquidGlass = true))
    }

    @Test
    fun `the title is 18 in Normal and 24 in Liquid Glass`() {
        assertEquals(18f, HeroRecipes.titleSp(liquidGlass = false))
        assertEquals(24f, HeroRecipes.titleSp(liquidGlass = true))
        assertEquals(4, HeroRecipes.TITLE_MAX_LINES)
    }

    @Test
    fun `the glass title is heavy tight and set on a 1 point 1 line`() {
        assertEquals(800, HeroRecipes.TITLE_GLASS_WEIGHT)
        assertEquals(-0.6f, HeroRecipes.TITLE_GLASS_TRACKING_SP)
        assertEquals(1.1f, HeroRecipes.TITLE_GLASS_LINE)
    }

    @Test
    fun `the byline is 12 point 5 over the backdrop and 12 in Normal`() {
        assertEquals(12.5f, HeroRecipes.bylineSp(liquidGlass = true))
        assertEquals(12f, HeroRecipes.bylineSp(liquidGlass = false))
    }

    @Test
    fun `the capitals facts are 11 point 5 bold tracked 1 point 1`() {
        assertEquals(11.5f, HeroRecipes.FACTS_SP)
        assertEquals(700, HeroRecipes.FACTS_WEIGHT)
        assertEquals(1.1f, HeroRecipes.FACTS_TRACKING_SP)
        assertEquals(9, HeroRecipes.FACTS_GAP_DP)
        assertEquals(6, HeroRecipes.FACTS_LINE_GAP_DP)
        assertEquals(3, HeroRecipes.FACTS_DOT_DP)
    }

    @Test
    fun `only Liquid Glass sets capitals facts`() {
        assertTrue(HeroRecipes.usesCapsFacts(liquidGlass = true))
        assertFalse(HeroRecipes.usesCapsFacts(liquidGlass = false))
    }

    @Test
    fun `the poster shadow is black at 45 percent`() {
        assertEquals(Argb.withAlpha(Argb.BLACK, 0.45), HeroRecipes.coverShadow())
        assertEquals(28.0, HeroRecipes.COVER_SHADOW_BLUR)
        assertEquals(10.0, HeroRecipes.COVER_SHADOW_DY)
    }

    @Test
    fun `the text over the backdrop is white in Liquid Glass whatever the appearance`() {
        val light = SurfaceTokens.Light
        assertTrue(HeroInk.onArt(liquidGlass = true, backdropShown = true))
        assertEquals(Argb.WHITE, HeroInk.title(onArt = true, themeText = light.text))
        assertEquals(Argb.withAlpha(Argb.WHITE, 0.72), HeroInk.byline(onArt = true, themeMuted = light.textMuted))
        assertEquals(Argb.withAlpha(Argb.WHITE, 0.86), HeroInk.facts(onArt = true, themeMuted = light.textMuted))
    }

    @Test
    fun `everywhere else the text is the themes own ink so Light keeps it`() {
        val light = SurfaceTokens.Light
        assertFalse(HeroInk.onArt(liquidGlass = false, backdropShown = true))
        assertFalse(HeroInk.onArt(liquidGlass = true, backdropShown = false))
        assertEquals(light.text, HeroInk.title(onArt = false, themeText = light.text))
        assertEquals(light.textMuted, HeroInk.byline(onArt = false, themeMuted = light.textMuted))
        assertEquals(light.textMuted, HeroInk.facts(onArt = false, themeMuted = light.textMuted))
    }

    @Test
    fun `the facts keep the order status score chapters`() {
        val facts = HeroFacts(MangaStatus.Ongoing, 8.3, 120)
        assertEquals(listOf(FactKind.Status, FactKind.Score, FactKind.Chapters), facts.kinds())
    }

    @Test
    fun `a fact the source did not send is left out`() {
        assertEquals(emptyList(), HeroFacts(MangaStatus.Unknown, null, 0).kinds())
        assertEquals(listOf(FactKind.Score), HeroFacts(MangaStatus.Unknown, 7.0, 0).kinds())
        assertEquals(listOf(FactKind.Status, FactKind.Chapters), HeroFacts(MangaStatus.Completed, null, 3).kinds())
    }

    @Test
    fun `the byline joins the author and the publisher with a middle dot`() {
        assertEquals("A. Writer  ·  Alpha Press", bylineOf("A. Writer", "Alpha Press"))
        assertEquals("A. Writer", bylineOf("A. Writer", null))
        assertEquals("Alpha Press", bylineOf("  ", "Alpha Press"))
        assertEquals("", bylineOf(null, null))
    }

    @Test
    fun `the facts of a header come from its status and score and the chapters listed`() {
        val header = previewHeader()
        assertEquals(HeroFacts(MangaStatus.Ongoing, 8.3, 42), heroFacts(header, 42))
    }

    @Test
    fun `five tags show before the more pill`() {
        assertEquals(5, TagRecipes.COLLAPSED_COUNT)
        assertEquals(5, TagRecipes.shownCount(total = 12, expanded = false))
        assertEquals(12, TagRecipes.shownCount(total = 12, expanded = true))
        assertEquals(4, TagRecipes.shownCount(total = 4, expanded = false))
        assertEquals(7, TagRecipes.hiddenCount(12))
        assertEquals(0, TagRecipes.hiddenCount(3))
    }

    @Test
    fun `the control exists only when tags are hidden`() {
        assertTrue(TagRecipes.canCollapse(6))
        assertFalse(TagRecipes.canCollapse(5))
        assertFalse(TagRecipes.canCollapse(0))
    }

    @Test
    fun `a tag is 11 point 5 with a 1 dp line and wider padding in Liquid Glass`() {
        assertEquals(11.5f, TagRecipes.TAG_SP)
        assertEquals(1, TagRecipes.BORDER_DP)
        assertEquals(8 to 4, TagRecipes.paddingDp(liquidGlass = false))
        assertEquals(11 to 5, TagRecipes.paddingDp(liquidGlass = true))
    }

    @Test
    fun `the toolbar buttons are 44 round with a 19 glyph on a black scrim at 32 percent`() {
        assertEquals(44, NavRecipes.BUTTON_DP)
        assertEquals(19, NavRecipes.GLYPH_DP)
        assertEquals(Argb.withAlpha(Argb.BLACK, 0.32), NavRecipes.scrim())
    }

    @Test
    fun `the glyph reads at 7 to 1 on black for every accent`() {
        for (palette in AccentPalettes.all) {
            val ink = NavRecipes.glyphInk(palette.tint)
            assertTrue(Argb.contrast(ink, Argb.BLACK) >= 7.0, "${palette.id} glyph is ${ink.toUInt().toString(16)}")
        }
    }

    @Test
    fun `the glyph takes the page accent and is never plain white`() {
        val default = NavRecipes.glyphInk(AccentPalettes.boundless.tint)
        val nova = NavRecipes.glyphInk(AccentPalettes.nova.tint)
        assertNotEquals(Argb.WHITE, default)
        assertNotEquals(Argb.WHITE, nova)
        assertNotEquals(default, nova)
    }

    @Test
    fun `the three buttons of the bar fit a 320 dp window`() {
        assertEquals(160, NavRecipes.rowWidthDp(3))
        for (width in listOf(320, 360, 393, 412)) assertTrue(NavRecipes.rowWidthDp(3) <= width)
    }
}
