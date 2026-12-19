package moe.boundless.ui.app.browse

import moe.boundless.core.model.SourceMedium
import moe.boundless.feature.browse.SourceBrowseUiState
import moe.boundless.feature.browse.catalog.CatalogKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The Comics and Novels switch on a source of both kinds, such as AsuraScans or Chikari. */
class SourceKindRulesTest {
    private val mixed = SourceBrowseUiState(source = sourceItem("asurascans"), showMediumToggle = true)

    @Test
    fun `a source of both kinds shows its chosen medium`() {
        assertEquals(CatalogKind.Comics, sourceKind(mixed, "asurascans"))
        assertEquals(CatalogKind.Novels, sourceKind(mixed.copy(medium = SourceMedium.Novel), "asurascans"))
    }

    @Test
    fun `a source of one kind has no switch`() {
        assertNull(sourceKind(mixed.copy(showMediumToggle = false), "asurascans"))
    }

    @Test
    fun `the state of another source is not shown`() {
        assertNull(sourceKind(mixed, "kagane"))
        assertNull(sourceKind(null, "asurascans"))
        assertNull(sourceKind(mixed, null))
    }

    @Test
    fun `a pick asks the source for that medium and All asks nothing`() {
        assertEquals(SourceMedium.Comics, sourceMedium(CatalogKind.Comics))
        assertEquals(SourceMedium.Novel, sourceMedium(CatalogKind.Novels))
        assertNull(sourceMedium(CatalogKind.All))
    }
}
