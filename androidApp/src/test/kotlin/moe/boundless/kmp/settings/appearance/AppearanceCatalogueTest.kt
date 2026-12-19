package moe.boundless.kmp.settings.appearance

import moe.boundless.core.model.design.CatalogueCoverSize
import moe.boundless.core.model.design.CatalogueEdgeBlur
import moe.boundless.core.model.design.CatalogueLayout
import moe.boundless.core.model.design.CatalogueRow
import moe.boundless.kmp.R
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The Merged Catalogue card of Appearance: its tags, its words and which note a row shows. */
class AppearanceCatalogueTest {
    private val names: Set<String> by lazy {
        val root =
            DocumentBuilderFactory
                .newInstance()
                .newDocumentBuilder()
                .parse(File("src/main/res/values/strings_appearance.xml"))
                .documentElement
        val nodes = root.getElementsByTagName("string")
        List(nodes.length) { (nodes.item(it) as Element).getAttribute("name") }.toSet()
    }

    @Test
    fun `every control of the card has a tag of its own under the appearance prefix`() {
        val tags =
            CatalogueRow.entries.map { AppearanceTags.catalogueRow(it) } +
                CatalogueLayout.GENRE_CHOICES.map { AppearanceTags.catalogueGenreRows(it) } +
                CatalogueLayout.ROW_SIZE_CHOICES.map { AppearanceTags.catalogueRowSize(it) } +
                CatalogueCoverSize.entries.map { AppearanceTags.catalogueCoverSize(it) } +
                CatalogueEdgeBlur.entries.map { AppearanceTags.catalogueEdgeBlur(it) } +
                AppearanceTags.CATALOGUE_BADGE +
                AppearanceTags.CATALOGUE_ALT_TITLES

        assertEquals(tags.size, tags.toSet().size)
        assertTrue(tags.all { it.startsWith("appearance_catalogue_") })
    }

    @Test
    fun `a row switch is tagged by the row`() {
        assertEquals("appearance_catalogue_row_latest", AppearanceTags.catalogueRow(CatalogueRow.Latest))
        assertEquals("appearance_catalogue_row_yourcatalogue", AppearanceTags.catalogueRow(CatalogueRow.YourCatalogue))
    }

    @Test
    fun `every choice has its word and its words exist in the strings file`() {
        val used =
            CatalogueRow.entries.map { it.labelRes() } +
                CatalogueCoverSize.entries.map { it.labelRes() } +
                CatalogueEdgeBlur.entries.map { it.labelRes() }

        assertEquals(used.size, used.toSet().size, "no two choices share a word")
        val expected =
            listOf(
                "appearance_catalogue_row_latest",
                "appearance_catalogue_row_popular",
                "appearance_catalogue_row_yours",
                "appearance_catalogue_row_genres",
                "appearance_catalogue_cover_small",
                "appearance_catalogue_cover_medium",
                "appearance_catalogue_cover_large",
                "appearance_catalogue_blur_off",
                "appearance_catalogue_blur_soft",
                "appearance_catalogue_blur_strong",
                "appearance_section_catalogue",
                "appearance_catalogue_row_note",
                "appearance_catalogue_row_last_note",
                "appearance_catalogue_genre_count",
                "appearance_catalogue_genre_count_note",
                "appearance_catalogue_row_size",
                "appearance_catalogue_row_size_note",
                "appearance_catalogue_cover_size",
                "appearance_catalogue_cover_size_note",
                "appearance_catalogue_badge",
                "appearance_catalogue_badge_note",
                "appearance_catalogue_edge_blur",
                "appearance_catalogue_edge_blur_note",
                "appearance_catalogue_alt_titles",
                "appearance_catalogue_alt_titles_note",
            )
        assertTrue(names.containsAll(expected), "missing: ${expected - names}")
    }

    @Test
    fun `the note of a row says it stays only for the last one on`() {
        val one = CatalogueRow.entries.fold(CatalogueLayout.Default) { layout, row -> layout.withRow(row, row == CatalogueRow.Genres) }

        assertEquals(R.string.appearance_catalogue_row_last_note, catalogueRowNoteRes(one, CatalogueRow.Genres))
        assertEquals(R.string.appearance_catalogue_row_note, catalogueRowNoteRes(one, CatalogueRow.Latest))
        assertEquals(R.string.appearance_catalogue_row_note, catalogueRowNoteRes(CatalogueLayout.Default, CatalogueRow.Genres))
    }
}
