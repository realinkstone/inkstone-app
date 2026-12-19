package moe.boundless.core.preferences.backup

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.reader.PageThumbAspect
import moe.boundless.core.model.reader.PageThumbSize
import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.core.model.search.SearchMatchScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The enum name pairs: every entry has a name, so a new entry cannot be left out of a file by accident. */
class BlobNamesTest {
    @Test
    fun `every enum entry the adapters use has a name`() {
        assertTrue(BlobNames.librarySort.covers(LibrarySortKey.entries))
        assertTrue(BlobNames.libraryDisplay.covers(LibraryDisplayMode.entries))
        assertTrue(BlobNames.libraryDensity.covers(LibraryGridDensity.entries))
        assertTrue(BlobNames.libraryReadout.covers(LibraryProgressReadout.entries))
        assertTrue(BlobNames.historySort.covers(HistorySortOrder.entries))
        assertTrue(BlobNames.searchScope.covers(SearchMatchScope.entries))
        assertTrue(BlobNames.searchKind.covers(SearchContentKind.entries))
        assertTrue(BlobNames.thumbSize.covers(PageThumbSize.entries))
        assertTrue(BlobNames.thumbAspect.covers(PageThumbAspect.entries))
        assertTrue(BlobNames.contentAction.covers(ContentAction.entries))
        assertTrue(BlobNames.contentRating.covers(ContentRating.entries))
    }

    @Test
    fun `a name reads back as its entry and an unknown name as the default`() {
        for (entry in LibrarySortKey.entries) {
            assertEquals(entry, BlobNames.librarySort.read(BlobNames.librarySort.of(entry), LibrarySortKey.Title))
        }
        assertEquals(LibrarySortKey.Title, BlobNames.librarySort.read("sortFromAFutureBuild", LibrarySortKey.Title))
        assertEquals(LibrarySortKey.Random, BlobNames.librarySort.read(null, LibrarySortKey.Random))
    }

    @Test
    fun `the names are the Dart enum names`() {
        assertEquals("dateAdded", BlobNames.librarySort.of(LibrarySortKey.DateAdded))
        assertEquals("compactGrid", BlobNames.libraryDisplay.of(LibraryDisplayMode.CompactGrid))
        assertEquals("titleDescending", BlobNames.historySort.of(HistorySortOrder.TitleDescending))
        assertEquals("novels", BlobNames.searchKind.of(SearchContentKind.Novels))
        assertEquals("restricted", BlobNames.contentRating.of(ContentRating.Restricted))
    }
}
