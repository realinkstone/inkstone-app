package moe.boundless.core.model.design

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CatalogueLayoutTest {
    @Test
    fun `the default layout is the page as it was before the choices`() {
        val layout = CatalogueLayout.Default

        assertTrue(layout.showLatest && layout.showPopular && layout.showYourCatalogue && layout.showGenres)
        assertEquals(6, layout.genreRows)
        assertEquals(15, layout.rowSize)
        assertEquals(CatalogueCoverSize.Medium, layout.coverSize)
        assertTrue(layout.sourceBadge)
        assertEquals(CatalogueEdgeBlur.Soft, layout.edgeBlur)
        assertTrue(layout.matchAltTitles)
        assertEquals(layout, layout.normalized())
    }

    @Test
    fun `numbers snap to the nearest choice the page offers`() {
        val odd = CatalogueLayout(genreRows = 7, rowSize = 18).normalized()
        assertEquals(6, odd.genreRows)
        assertEquals(15, odd.rowSize)

        val low = CatalogueLayout(genreRows = -4, rowSize = 0).normalized()
        assertEquals(3, low.genreRows)
        assertEquals(10, low.rowSize)

        val high = CatalogueLayout(genreRows = 99, rowSize = 500).normalized()
        assertEquals(12, high.genreRows)
        assertEquals(24, high.rowSize)
    }

    @Test
    fun `a layout with every row off shows Latest again`() {
        val none = CatalogueLayout(showLatest = false, showPopular = false, showYourCatalogue = false, showGenres = false)

        assertFalse(none.anyRow)
        assertTrue(none.normalized().showLatest)
        assertTrue(none.normalized().anyRow)
    }

    @Test
    fun `a row switches off and on`() {
        val off = CatalogueLayout.Default.withRow(CatalogueRow.Popular, false)

        assertFalse(off.shows(CatalogueRow.Popular))
        assertTrue(off.shows(CatalogueRow.Latest))
        assertTrue(off.withRow(CatalogueRow.Popular, true).shows(CatalogueRow.Popular))
    }

    @Test
    fun `the last row on cannot be switched off`() {
        var layout = CatalogueLayout.Default
        for (row in CatalogueRow.entries.dropLast(1)) layout = layout.withRow(row, false)
        assertEquals(listOf(CatalogueRow.Genres), CatalogueRow.entries.filter { layout.shows(it) })

        val same = layout.withRow(CatalogueRow.Genres, false)

        assertSame(layout, same)
        assertTrue(same.shows(CatalogueRow.Genres))
    }

    @Test
    fun `every row answers to its own switch`() {
        for (row in CatalogueRow.entries) {
            val off = CatalogueLayout.Default.withRow(row, false)
            assertFalse(off.shows(row), "$row is off")
            for (other in CatalogueRow.entries - row) assertTrue(off.shows(other), "$other stays on with $row off")
        }
    }

    @Test
    fun `stored names parse and an unknown or missing one is the default`() {
        for (size in CatalogueCoverSize.entries) assertEquals(size, CatalogueCoverSize.parse(size.storedName))
        for (blur in CatalogueEdgeBlur.entries) assertEquals(blur, CatalogueEdgeBlur.parse(blur.storedName))
        assertEquals(CatalogueCoverSize.Medium, CatalogueCoverSize.parse("huge"))
        assertEquals(CatalogueCoverSize.Medium, CatalogueCoverSize.parse(null))
        assertEquals(CatalogueEdgeBlur.Soft, CatalogueEdgeBlur.parse("max"))
        assertEquals(CatalogueEdgeBlur.Soft, CatalogueEdgeBlur.parse(null))
    }

    @Test
    fun `the sizes and strengths grow in order and Off is none`() {
        assertTrue(CatalogueCoverSize.Small.scale < CatalogueCoverSize.Medium.scale)
        assertTrue(CatalogueCoverSize.Medium.scale < CatalogueCoverSize.Large.scale)
        assertEquals(1f, CatalogueCoverSize.Medium.scale)
        assertEquals(0f, CatalogueEdgeBlur.Off.strength)
        assertTrue(CatalogueEdgeBlur.Soft.strength < CatalogueEdgeBlur.Strong.strength)
    }

    @Test
    fun `appearance normalizes its catalogue layout`() {
        val settings = AppearanceSettings(catalogue = CatalogueLayout(genreRows = 8, rowSize = 20)).normalized()

        assertEquals(9, settings.catalogue.genreRows)
        assertEquals(24, settings.catalogue.rowSize)
    }
}
