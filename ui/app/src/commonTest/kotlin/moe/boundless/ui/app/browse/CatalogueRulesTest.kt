package moe.boundless.ui.app.browse

import moe.boundless.core.model.catalog.CatalogProgress
import moe.boundless.feature.browse.catalog.CatalogOrder
import moe.boundless.feature.browse.catalog.CatalogueGridEvent
import moe.boundless.feature.browse.catalog.CatalogueGridUiState
import moe.boundless.feature.browse.catalog.MergedCatalogueEvent
import moe.boundless.feature.browse.catalog.MergedCatalogueUiState
import kotlin.test.Test
import kotlin.test.assertEquals

class CatalogueRulesTest {
    @Test
    fun `the page waits for the first read of the store`() {
        assertEquals(CatalogueBody.Loading, CatalogueRules.bodyOf(MergedCatalogueUiState(isLoaded = false)))
    }

    @Test
    fun `the page waits while the build has found nothing yet`() {
        val state = MergedCatalogueUiState(isLoaded = true, sourceCount = 3, progress = CatalogProgress(building = true))
        assertEquals(CatalogueBody.Loading, CatalogueRules.bodyOf(state))
    }

    @Test
    fun `the page waits while the crawl has not looked at the sources yet`() {
        val state = MergedCatalogueUiState(isLoaded = true, sourceCount = 3, progress = CatalogProgress(sourcesTotal = 0))
        assertEquals(CatalogueBody.Loading, CatalogueRules.bodyOf(state))
    }

    @Test
    fun `nothing seen and nothing on its way is empty`() {
        val state = MergedCatalogueUiState(isLoaded = true, sourceCount = 0)
        assertEquals(CatalogueBody.Empty, CatalogueRules.bodyOf(state))
    }

    @Test
    fun `titles held show as rows even while more are on their way`() {
        val state =
            MergedCatalogueUiState(
                isLoaded = true,
                catalogueCount = 40,
                sourceCount = 3,
                progress = CatalogProgress(titles = 40, sourcesDone = 1, sourcesTotal = 3, building = true),
            )
        assertEquals(CatalogueBody.Rows, CatalogueRules.bodyOf(state))
    }

    @Test
    fun `the note stays hidden until the build has looked at the sources`() {
        assertEquals(CatalogueNote.Hidden, CatalogueRules.noteOf(CatalogProgress()))
    }

    @Test
    fun `the note says how much is held and how many sources were read`() {
        assertEquals(CatalogueNote.Idle(titles = 48210, sources = 412), CatalogueRules.noteOf(CatalogProgress(48210, 412, 412)))
        assertEquals(
            CatalogueNote.Building(titles = 48210, done = 391, total = 412),
            CatalogueRules.noteOf(CatalogProgress(48210, 391, 412, building = true)),
        )
    }

    @Test
    fun `a count has its thousands set apart`() {
        assertEquals("0", CatalogueRules.grouped(0))
        assertEquals("999", CatalogueRules.grouped(999))
        assertEquals("1,000", CatalogueRules.grouped(1000))
        assertEquals("48,210", CatalogueRules.grouped(48210))
        assertEquals("1,234,567", CatalogueRules.grouped(1234567))
        assertEquals("-12,345", CatalogueRules.grouped(-12345))
    }

    @Test
    fun `a hidden cover offers to be shown and not opened`() {
        assertEquals(listOf(CatalogueAction.Reveal), CatalogueCardRules.linesOf(hidden = true, canCopy = false))
        assertEquals(listOf(CatalogueAction.Open), CatalogueCardRules.linesOf(hidden = false, canCopy = false))
    }

    @Test
    fun `copying the name is offered where the host can copy`() {
        assertEquals(listOf(CatalogueAction.Open, CatalogueAction.Copy), CatalogueCardRules.linesOf(hidden = false, canCopy = true))
        assertEquals(listOf(CatalogueAction.Reveal, CatalogueAction.Copy), CatalogueCardRules.linesOf(hidden = true, canCopy = true))
    }

    @Test
    fun `a card counts the sources beyond the one that shows`() {
        assertEquals(0, CatalogueCardRules.moreSources(catalogCard(sources = 1)))
        assertEquals(2, CatalogueCardRules.moreSources(catalogCard(sources = 3)))
        assertEquals(0, CatalogueCardRules.moreSources(catalogCard(sources = 0)))
    }

    @Test
    fun `a card says its chapters and nothing without them`() {
        assertEquals(CatalogueFact.Episodes(12), CatalogueCardRules.factOf(catalogCard(chapters = 12)))
        assertEquals(CatalogueFact.None, CatalogueCardRules.factOf(catalogCard(chapters = null)))
    }

    @Test
    fun `a tap on the merged page shows a hidden cover and opens a shown one`() {
        val hidden = catalogCard(blurred = true)
        val shown = catalogCard(blurred = false)
        assertEquals(MergedCatalogueEvent.Reveal(hidden), CatalogueCardRules.tapEvent(hidden))
        assertEquals(MergedCatalogueEvent.Open(shown), CatalogueCardRules.tapEvent(shown))
    }

    @Test
    fun `the grid waits for the first page`() {
        assertEquals(CatalogueGridBody.Loading, CatalogueGridRules.bodyOf(CatalogueGridUiState(isLoaded = false)))
        assertEquals(CatalogueGridBody.Loading, CatalogueGridRules.bodyOf(CatalogueGridUiState(isLoaded = true, endReached = false)))
    }

    @Test
    fun `an empty grid at the end says nothing matches`() {
        assertEquals(CatalogueGridBody.Empty, CatalogueGridRules.bodyOf(CatalogueGridUiState(isLoaded = true, endReached = true)))
    }

    @Test
    fun `cards show as a grid`() {
        val state = CatalogueGridUiState(isLoaded = true, cards = listOf(catalogCard()), total = 1)
        assertEquals(CatalogueGridBody.Grid, CatalogueGridRules.bodyOf(state))
    }

    @Test
    fun `a tap on the grid shows a hidden cover and opens a shown one`() {
        val hidden = catalogCard(blurred = true)
        val shown = catalogCard(blurred = false)
        assertEquals(CatalogueGridEvent.Reveal(hidden), CatalogueGridRules.tapEvent(hidden))
        assertEquals(CatalogueGridEvent.Open(shown), CatalogueGridRules.tapEvent(shown))
    }

    @Test
    fun `every order has words`() {
        for (order in CatalogOrder.entries) order.words()
    }
}
