package moe.boundless.feature.reader.sheets

import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.reader.ChapterOrder
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ReaderChapterList
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.feature.reader.MANGA
import moe.boundless.feature.reader.SRC
import moe.boundless.feature.reader.open.OpenResult
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.rules.StartPosition
import moe.boundless.feature.reader.sheets.chapters.ChapterListing
import moe.boundless.feature.reader.sheets.chapters.ListingFilter
import kotlin.test.Test
import kotlin.test.assertEquals

private fun listingOf(
    chapters: List<SourceChapter>,
    comics: ComicReaderSettings = ComicReaderSettings(chapterOrder = ChapterOrder.OldestFirst),
    requested: String = chapters.first().id,
): ChapterListing {
    val list = ReaderChapterList.of(chapters, requested)
    val ready =
        OpenResult.Ready(
            source = testInstalled(SRC),
            client = FakeSourceClient(SRC),
            details = testManga(MANGA),
            kind = ReaderKind.Comic,
            list = list,
            index = list.startIndex,
            start = StartPosition(0.0, isSeed = false),
        )
    return ChapterListing.of(ready, comics)
}

private fun numbered(vararg numbers: Double): List<SourceChapter> =
    numbers.mapIndexed { i, n -> testChapter(id = "c$i", name = "Chapter $n", number = n) }

/** The filters of the chapter sheet, ported from the Flutter `filterChapterIndices` and `canonicalChapterIndices`. */
class ChapterListingTest {
    @Test
    fun `with no chapter on screen hide read removes every read chapter`() {
        val listing = listingOf(numbered(1.0, 2.0, 3.0, 4.0))

        val visible = listing.visible(ListingFilter(hideRead = true, read = setOf("c0", "c2"), resume = null))

        assertEquals(listOf(1, 3), visible)
    }

    @Test
    fun `hide read keeps the chapter on screen and the read chapters after it`() {
        val listing = listingOf(numbered(1.0, 2.0, 3.0, 4.0, 5.0))

        val visible = listing.visible(ListingFilter(hideRead = true, read = setOf("c0", "c1", "c2", "c4"), resume = 2))

        assertEquals(listOf(2, 3, 4), visible)
    }

    @Test
    fun `hide read off lists every chapter`() {
        val listing = listingOf(numbered(1.0, 2.0, 3.0))

        assertEquals(listOf(0, 1, 2), listing.visible(ListingFilter(hideRead = false, read = setOf("c0", "c1", "c2"), resume = 1)))
    }

    @Test
    fun `merging happens among the chapters that matched the search`() {
        val chapters =
            listOf(
                testChapter(id = "a", name = "Arc A", number = 1.0),
                testChapter(id = "b", name = "Arc B", number = 1.0),
                testChapter(id = "c", name = "Arc A retake", number = 1.0),
            )
        val listing = listingOf(chapters, ComicReaderSettings(skipDuplicatedChapters = true))

        // All three share number 1; the last one that matches stands for the number.
        assertEquals(listOf(2), listing.visible(ListingFilter()))
        assertEquals(listOf(2), listing.visible(ListingFilter(query = "arc a")))
        assertEquals(listOf(1), listing.visible(ListingFilter(query = "arc b")))
    }

    @Test
    fun `merging leaves chapters with no number alone`() {
        val chapters = List(3) { testChapter(id = "n$it", name = "Oneshot $it", number = 0.0) }
        val listing = listingOf(chapters, ComicReaderSettings(skipDuplicatedChapters = true))

        assertEquals(listOf(0, 1, 2), listing.visible(ListingFilter()))
    }

    @Test
    fun `a whole number wins its group whatever the order of the source`() {
        val chapters =
            listOf(
                testChapter(id = "a", name = "Five point one", number = 5.1),
                testChapter(id = "b", name = "Five", number = 5.0),
                testChapter(id = "c", name = "Five point two", number = 5.2),
            )
        val listing = listingOf(chapters, ComicReaderSettings(skipSubChapters = true))

        assertEquals(listOf("b"), listing.visible(ListingFilter()).map { listing.entries[it].chapter.id })
    }

    @Test
    fun `a group with no whole number falls back to its last sub chapter`() {
        val chapters =
            listOf(
                testChapter(id = "a", name = "Seven point one", number = 7.1),
                testChapter(id = "b", name = "Seven point two", number = 7.2),
                testChapter(id = "c", name = "Eight", number = 8.0),
            )
        val listing = listingOf(chapters, ComicReaderSettings(skipSubChapters = true))

        assertEquals(listOf("b", "c"), listing.visible(ListingFilter()).map { listing.entries[it].chapter.id })
    }

    @Test
    fun `the listed chapters ignore hide read and the search`() {
        val listing = listingOf(numbered(1.0, 2.0, 3.0))

        assertEquals(listOf(0, 1, 2), listing.listed)
    }

    @Test
    fun `rows come newest first when the order says so`() {
        val listing = listingOf(numbered(1.0, 2.0, 3.0), ComicReaderSettings(chapterOrder = ChapterOrder.NewestFirst))

        val rows = listing.rows(listing.visible(ListingFilter()), read = emptySet(), currentId = "c1")

        assertEquals(listOf("c2", "c1", "c0"), rows.map { it.chapterId })
        assertEquals(listOf(false, true, false), rows.map { it.isCurrent })
    }

    @Test
    fun `an id the list repeats is one entry at its first place`() {
        val chapters =
            listOf(
                testChapter(id = "x", name = "First", number = 1.0),
                testChapter(id = "x", name = "Second", number = 2.0),
                testChapter(id = "y", name = "Third", number = 3.0),
            )
        val listing = listingOf(chapters)

        assertEquals(listOf("x", "y"), listing.entries.map { it.chapter.id })
        assertEquals("First", listing.entries[0].label)
        assertEquals(0, listing.indexOf("x"))
        assertEquals(-1, listing.indexOf("z"))
    }

    @Test
    fun `a search by exact number does not match a longer number`() {
        val listing = listingOf(numbered(1.0, 12.0, 112.0, 12.5))

        // "12" is the number of one chapter and part of the name of three.
        assertEquals(listOf(1), listing.visible(ListingFilter(query = "12")).filter { listing.entries[it].numberText == "12" })
        // The listing is in reading order, so 12.5 stands after 12 and before 112.
        val found = listing.visible(ListingFilter(query = "12.5"))
        assertEquals(listOf("12.5"), found.map { listing.entries[it].numberText })
    }
}
