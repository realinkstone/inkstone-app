package moe.boundless.kmp.ui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** The benchmark module finds nodes by these exact strings, so a rename must fail here first. */
class TestTagsTest {
    @Test
    fun `the fixed tags are the names the benchmarks use`() {
        assertEquals("tab_library", TestTags.TAB_LIBRARY)
        assertEquals("tab_browse", TestTags.TAB_BROWSE)
        assertEquals("tab_search", TestTags.TAB_SEARCH)
        assertEquals("tab_history", TestTags.TAB_HISTORY)
        assertEquals("tab_settings", TestTags.TAB_SETTINGS)
        assertEquals("more_sources", TestTags.MORE_SOURCES)
        assertEquals("sources_list", TestTags.SOURCES_LIST)
        assertEquals("add_repo_field", TestTags.ADD_REPO_FIELD)
        assertEquals("add_repo_button", TestTags.ADD_REPO_BUTTON)
        assertEquals("repo_terms_confirm", TestTags.REPO_TERMS_CONFIRM)
        assertEquals("repo_terms_cancel", TestTags.REPO_TERMS_CANCEL)
        assertEquals("catalog_list", TestTags.CATALOG_LIST)
        assertEquals("browse_grid", TestTags.BROWSE_GRID)
        assertEquals("browse_search", TestTags.BROWSE_SEARCH)
        assertEquals("series_chapters", TestTags.SERIES_CHAPTERS)
        assertEquals("continue_button", TestTags.CONTINUE_BUTTON)
    }

    @Test
    fun `the Sources tab is gone and no fixed tag repeats`() {
        val source = File("src/main/kotlin/moe/boundless/kmp/ui/TestTags.kt").readText()
        val values = Regex("const val [A-Z_]+ = \"([^\"]+)\"").findAll(source).map { it.groupValues[1] }.toList()

        assertFalse(source.contains("TAB_SOURCES"))
        assertEquals(values.size, values.toSet().size)
    }

    @Test
    fun `the tags built from an id are the names the benchmarks use`() {
        assertEquals("source_row_mangadex", TestTags.sourceRow("mangadex"))
        assertEquals("repo_terms_check_2", TestTags.repoTermsCheck(2))
        assertEquals("repo_row_https://boundless.moe/repo", TestTags.repoRow("https://boundless.moe/repo"))
        assertEquals("install_mangadex", TestTags.install("mangadex"))
        assertEquals("browse_source_mangadex", TestTags.browseSource("mangadex"))
        assertEquals("feed_chip_latest", TestTags.feedChip("latest"))
        assertEquals("title_card_m42", TestTags.titleCard("m42"))
        assertEquals("chapter_row_c7", TestTags.chapterRow("c7"))
    }
}
