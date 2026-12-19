package moe.boundless.ui.app.library

import moe.boundless.core.model.library.ContinueRailStyle
import kotlin.test.Test
import kotlin.test.assertEquals

/** The numbers of the Continue shelf. */
class ShelfRecipesTest {
    @Test
    fun `a phone card is 86 percent of the width between the gutters`() {
        assertEquals((360.0 - 36.0) * 0.86, ShelfRecipes.cardWidthDp(360.0), 1e-9)
    }

    @Test
    fun `a narrow window holds the card at its minimum`() {
        assertEquals(248.0, ShelfRecipes.cardWidthDp(200.0))
    }

    @Test
    fun `a wide window holds the card at its maximum`() {
        assertEquals(316.0, ShelfRecipes.cardWidthDp(1200.0))
    }

    @Test
    fun `the percent rounds half up and stays within 0 to 100`() {
        assertEquals(0, ShelfRecipes.percent(0))
        assertEquals(42, ShelfRecipes.percent(420))
        assertEquals(43, ShelfRecipes.percent(425))
        assertEquals(100, ShelfRecipes.percent(2000))
        assertEquals(0, ShelfRecipes.percent(-5))
    }

    @Test
    fun `the bar fill follows the permille and is clamped`() {
        assertEquals(0.5f, ShelfRecipes.fraction(500))
        assertEquals(1f, ShelfRecipes.fraction(5000))
        assertEquals(0f, ShelfRecipes.fraction(-1))
    }

    @Test
    fun `the cover is two wide to three tall`() {
        assertEquals(ShelfRecipes.COVER_HEIGHT_DP * 2, ShelfRecipes.COVER_WIDTH_DP * 3)
    }

    @Test
    fun `the Covers tile is 104 by 156 on a phone and 120 by 180 from 600 wide`() {
        val phone = ShelfRecipes.railMetrics(ContinueRailStyle.Covers, 599.0)
        assertEquals(ShelfRecipes.RailMetrics(gapDp = 14, coverWidthDp = 104, coverHeightDp = 156), phone)
        val wide = ShelfRecipes.railMetrics(ContinueRailStyle.Covers, 600.0)
        assertEquals(ShelfRecipes.RailMetrics(gapDp = 14, coverWidthDp = 120, coverHeightDp = 180), wide)
    }

    @Test
    fun `the Compact tile is 72 by 100 whatever the window`() {
        val expected = ShelfRecipes.RailMetrics(gapDp = 10, coverWidthDp = 72, coverHeightDp = 100)
        assertEquals(expected, ShelfRecipes.railMetrics(ContinueRailStyle.Compact, 360.0))
        assertEquals(expected, ShelfRecipes.railMetrics(ContinueRailStyle.Compact, 1200.0))
    }

    @Test
    fun `the Cards style keeps the cover of the shelf card`() {
        val cards = ShelfRecipes.railMetrics(ContinueRailStyle.Cards, 360.0)
        assertEquals(ShelfRecipes.COVER_WIDTH_DP, cards.coverWidthDp)
        assertEquals(ShelfRecipes.COVER_HEIGHT_DP, cards.coverHeightDp)
        assertEquals(ShelfRecipes.CARD_GAP_DP, cards.gapDp)
    }
}
