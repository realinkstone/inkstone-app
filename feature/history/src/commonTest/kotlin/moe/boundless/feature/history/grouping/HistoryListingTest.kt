package moe.boundless.feature.history.grouping

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.library.HistoryLibraryScope
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.library.TitleOverrides
import moe.boundless.data.testing.testInstalled
import moe.boundless.feature.history.HistoryEmptyReason
import moe.boundless.feature.history.HistoryFilters
import moe.boundless.feature.history.HistoryRow
import moe.boundless.feature.history.RecencyBucket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HistoryListingTest {
    private fun HistoryListing.rows(): List<HistoryRow> = sections.flatMap { it.rows }

    private fun HistoryListing.titles(): List<String> = rows().map { it.title }

    // The rows

    @Test
    fun `a row carries what the view draws`() {
        val record =
            rec("Solo", hoursAgo(2), number = 7.0, cover = "https://cdn.example.com/solo.jpg", sourceLabel = "Toonily", novel = true)

        val row = buildHistory(historyInputs(listOf(record))).rows().single()

        assertEquals("toonily:Solo", row.key)
        assertEquals(seriesOf("Solo"), row.series)
        assertEquals("Solo", row.title)
        assertEquals("Toonily", row.sourceLabel)
        assertEquals("https://cdn.example.com/solo.jpg", row.cover?.url)
        assertEquals("toonily", row.cover?.sourceId)
        assertEquals("c7", row.chapterId)
        assertEquals("Chapter 7", row.chapterLabel)
        assertEquals(hoursAgo(2).toEpochMilliseconds(), row.timestampEpochMillis)
        assertEquals(500, row.progressPermille)
        assertTrue(row.isNovel)
        assertFalse(row.inLibrary)
        assertEquals(0, row.otherChapterCount)
        assertTrue(row.otherChapters.isEmpty())
        assertFalse(row.expanded)
        assertFalse(row.coverBlurred)
    }

    @Test
    fun `the sections follow the buckets and count the titles`() {
        val listing = buildHistory(historyInputs(listOf(rec("a", hoursAgo(1)), rec("b", daysAgo(1)), rec("c", daysAgo(9)))))

        assertEquals(
            listOf<RecencyBucket?>(RecencyBucket.Today, RecencyBucket.Yesterday, RecencyBucket.LastWeek),
            listing.sections.map { it.bucket },
        )
        assertEquals(3, listing.titleCount)
        assertNull(listing.emptyReason)
    }

    @Test
    fun `a finished chapter reads one thousand whatever was saved`() {
        val rows =
            buildHistory(
                historyInputs(listOf(rec("done", progress = 0.99), rec("zero", progress = 0.0), rec("part", progress = 0.256))),
            ).rows()

        assertEquals(1000, rows.first { it.title == "done" }.progressPermille)
        assertEquals(0, rows.first { it.title == "zero" }.progressPermille)
        assertEquals(256, rows.first { it.title == "part" }.progressPermille)
    }

    @Test
    fun `a blank cover address is no cover`() {
        val rows = buildHistory(historyInputs(listOf(rec("a", cover = " "), rec("b", cover = null)))).rows()

        assertTrue(rows.all { it.cover == null })
    }

    @Test
    fun `a blank chapter label is named by its place in the list`() {
        val row = buildHistory(historyInputs(listOf(rec("a", label = "", index = 11)))).rows().single()

        assertEquals("Chapter 12", row.chapterLabel)
    }

    @Test
    fun `a blank source label falls back to the source id`() {
        val row = buildHistory(historyInputs(listOf(rec("a", sourceLabel = "")))).rows().single()

        assertEquals("toonily", row.sourceLabel)
    }

    @Test
    fun `inLibrary comes from the saved keys`() {
        val records = listOf(rec("saved"), rec("unsaved"), rec("saved", source = "asura", manga = "saved"))

        val rows = buildHistory(historyInputs(records, saved = setOf("toonily:saved"))).rows()

        assertEquals(setOf("toonily:saved"), rows.filter { it.inLibrary }.map { it.key }.toSet())
    }

    @Test
    fun `other chapters are counted over every record of the title`() {
        val records =
            listOf(
                rec("Solo", hoursAgo(1), number = 20.0),
                rec("Solo", hoursAgo(2), number = 19.0),
                rec("Solo", hoursAgo(3), number = 18.0),
                rec("Other", hoursAgo(1), number = 1.0),
            )

        val rows = buildHistory(historyInputs(records)).rows()

        assertEquals(2, rows.first { it.title == "Solo" }.otherChapterCount)
        assertEquals(0, rows.first { it.title == "Other" }.otherChapterCount)
    }

    @Test
    fun `an expanded row lists the other chapters newest first with their progress`() {
        val records =
            listOf(
                rec("Solo", hoursAgo(5), number = 20.0),
                rec("Solo", hoursAgo(3), number = 18.0, progress = 0.99),
                rec("Solo", hoursAgo(9), number = 19.0, progress = 0.25),
            )

        val row = buildHistory(historyInputs(records, expanded = setOf("toonily:Solo"))).rows().single()

        assertTrue(row.expanded)
        assertEquals(listOf("c18", "c19"), row.otherChapters.map { it.chapterId })
        assertEquals(listOf(1000, 250), row.otherChapters.map { it.progressPermille })
        assertEquals(hoursAgo(3).toEpochMilliseconds(), row.otherChapters.first().timestampEpochMillis)
        assertEquals("Chapter 18", row.otherChapters.first().chapterLabel)
    }

    @Test
    fun `the other chapters of a row are those of its title and no other`() {
        val records =
            listOf(
                rec("Solo", hoursAgo(1), number = 5.0),
                rec("Solo", hoursAgo(2), number = 4.0, source = "asura"),
            )

        val rows = buildHistory(historyInputs(records, expanded = setOf("toonily:Solo", "asura:Solo"))).rows()

        assertTrue(rows.all { it.otherChapters.isEmpty() })
    }

    @Test
    fun `a collapsed row lists no other chapter`() {
        val records = listOf(rec("Solo", hoursAgo(1), number = 5.0), rec("Solo", hoursAgo(2), number = 4.0))

        val row = buildHistory(historyInputs(records)).rows().single()

        assertEquals(1, row.otherChapterCount)
        assertTrue(row.otherChapters.isEmpty())
    }

    @Test
    fun `the record behind each row is kept for the events that name a row`() {
        val furthest = rec("Solo", hoursAgo(2), number = 20.0)
        val listing = buildHistory(historyInputs(listOf(rec("Solo", hoursAgo(1), number = 5.0), furthest)))

        assertEquals(mapOf("toonily:Solo" to furthest), listing.shown)
    }

    @Test
    fun `the order and the grouping switch come from the inputs`() {
        val records = listOf(rec("b", hoursAgo(1)), rec("a", hoursAgo(2)))

        val byTitle = buildHistory(historyInputs(records, sort = HistorySortOrder.TitleAscending))
        assertEquals(listOf("a", "b"), byTitle.titles())
        assertNull(byTitle.sections.single().bucket)

        val flat = buildHistory(historyInputs(records, groupByDate = false))
        assertEquals(listOf("b", "a"), flat.titles())
        assertNull(flat.sections.single().bucket)
    }

    // Empty states

    @Test
    fun `nothing read gives the no history reason`() {
        val listing = buildHistory(historyInputs(emptyList()))

        assertEquals(HistoryEmptyReason.NoHistory, listing.emptyReason)
        assertTrue(listing.sections.isEmpty())
        assertEquals(0, listing.titleCount)
    }

    @Test
    fun `a search that matches nothing gives no matches and keeps the pills and counts`() {
        val listing = buildHistory(historyInputs(listOf(rec("a"), rec("b", source = "asura")), search = "zzz"))

        assertEquals(HistoryEmptyReason.NoMatches, listing.emptyReason)
        assertTrue(listing.sections.isEmpty())
        assertEquals(2, listing.sourcePills.size)
        assertEquals(2, listing.facetCounts.comics)
    }

    @Test
    fun `a facet that matches nothing gives no matches`() {
        val filters = HistoryFilters(libraryScope = HistoryLibraryScope.InLibrary)

        val listing = buildHistory(historyInputs(listOf(rec("a")), filters = filters))

        assertEquals(HistoryEmptyReason.NoMatches, listing.emptyReason)
    }

    @Test
    fun `the search and the facets move the rows and nothing else`() {
        val records = listOf(rec("alpha"), rec("beta", source = "asura"), rec("gamma", novel = true))
        val whole = buildHistory(historyInputs(records, saved = setOf("toonily:alpha")))

        val narrowed =
            buildHistory(
                historyInputs(
                    records,
                    saved = setOf("toonily:alpha"),
                    search = "alp",
                    filters = HistoryFilters(sourceIds = setOf("toonily")),
                ),
            )

        assertEquals(listOf("alpha"), narrowed.titles())
        assertEquals(whole.sourcePills, narrowed.sourcePills)
        assertEquals(whole.facetCounts, narrowed.facetCounts)
    }

    @Test
    fun `the facet counts count the saved and the downloaded titles once`() {
        val records = listOf(rec("a"), rec("a", chapter = "c2"), rec("b"), rec("c", novel = true))

        val counts =
            buildHistory(historyInputs(records, saved = setOf("toonily:a"), downloaded = setOf(seriesOf("b")))).facetCounts

        assertEquals(1, counts.inLibrary)
        assertEquals(2, counts.notInLibrary)
        assertEquals(1, counts.downloaded)
        assertEquals(2, counts.comics)
        assertEquals(1, counts.novels)
    }

    @Test
    fun `downloaded only keeps the titles with a downloaded chapter`() {
        val records = listOf(rec("a"), rec("b"))

        val listing =
            buildHistory(historyInputs(records, downloaded = setOf(seriesOf("b")), filters = HistoryFilters(downloadedOnly = true)))

        assertEquals(listOf("b"), listing.titles())
    }

    // The content rules

    private val signedOut = ContentRules(signedIn = false)
    private val signedIn = ContentRules(signedIn = true)

    // Inkstone has no signed out floor, so a reader who hides mature titles is the strict case here.
    private val hideMature = LibraryContentSettings(matureAction = ContentAction.Hide)

    @Test
    fun `a mature title that was read and never saved follows the library action signed in or not`() {
        val records = listOf(rec("mature", rating = ContentRating.Mature), rec("plain"))

        assertEquals(setOf("mature", "plain"), buildHistory(historyInputs(records, rules = signedOut)).titles().toSet())
        assertEquals(setOf("mature", "plain"), buildHistory(historyInputs(records, rules = signedIn)).titles().toSet())
        assertEquals(listOf("plain"), buildHistory(historyInputs(records, rules = signedOut, actions = hideMature)).titles())
        assertEquals(listOf("plain"), buildHistory(historyInputs(records, rules = signedIn, actions = hideMature)).titles())
    }

    @Test
    fun `a title the rules blur has its cover blurred until it is revealed`() {
        val records = listOf(rec("mature", rating = ContentRating.Mature))

        val blurred = buildHistory(historyInputs(records, rules = signedIn)).rows().single()
        assertTrue(blurred.coverBlurred)

        val revealed = buildHistory(historyInputs(records, rules = signedIn, revealed = setOf("toonily:mature"))).rows().single()
        assertFalse(revealed.coverBlurred)
    }

    @Test
    fun `revealing one cover leaves the others blurred`() {
        val records = listOf(rec("one", rating = ContentRating.Mature), rec("two", rating = ContentRating.Mature))

        val rows = buildHistory(historyInputs(records, rules = signedIn, revealed = setOf("toonily:one"))).rows()

        assertEquals(mapOf("one" to false, "two" to true), rows.associate { it.title to it.coverBlurred })
    }

    @Test
    fun `the library actions decide and not the browse ones`() {
        val records = listOf(rec("mature", rating = ContentRating.Mature))
        val browseHides = ContentRules(ContentSettings(matureAction = ContentAction.Hide), signedIn = true)

        val shown =
            buildHistory(historyInputs(records, rules = browseHides, actions = LibraryContentSettings(matureAction = ContentAction.Show)))
        assertFalse(shown.rows().single().coverBlurred)

        val hidden =
            buildHistory(historyInputs(records, rules = signedIn, actions = LibraryContentSettings(matureAction = ContentAction.Hide)))
        assertTrue(hidden.rows().isEmpty())
    }

    @Test
    fun `a restricted title stays hidden until restricted content is unlocked`() {
        val records = listOf(rec("restricted", rating = ContentRating.Restricted))
        val unlocked = ContentRules(ContentSettings(unrestrictedUnlocked = true), signedIn = true)
        val show = LibraryContentSettings(restrictedAction = ContentAction.Show)

        val locked = ContentRules(ContentSettings(unrestrictedUnlocked = false), signedIn = true)

        assertTrue(buildHistory(historyInputs(records, rules = locked, actions = show)).rows().isEmpty())
        assertEquals(1, buildHistory(historyInputs(records, rules = unlocked, actions = show)).rows().size)
    }

    @Test
    fun `a row with no rating from a source whose floor is mature is hidden and from a safe source is shown`() {
        val records = listOf(rec("floored", source = "asura"), rec("safe", source = "toonily"))
        val installed =
            listOf(
                testInstalled("asura", ratingOverride = SourceContentRating.Mature),
                testInstalled("toonily", rating = SourceContentRating.Safe),
            )

        assertEquals(
            listOf("safe"),
            buildHistory(historyInputs(records, rules = signedOut, actions = hideMature, installed = installed)).titles(),
        )
        assertEquals(2, buildHistory(historyInputs(records, rules = signedIn, installed = installed)).rows().size)
    }

    @Test
    fun `a source floor raises a lower rating on the row`() {
        val records = listOf(rec("unknownRated", source = "asura", rating = ContentRating.Unknown))
        val installed = listOf(testInstalled("asura", ratingOverride = SourceContentRating.Mature))

        assertTrue(buildHistory(historyInputs(records, rules = signedOut, actions = hideMature, installed = installed)).rows().isEmpty())
    }

    @Test
    fun `a title of a source that is not installed is judged by its own rating alone`() {
        val records = listOf(rec("gone", source = "removed"), rec("goneMature", source = "removed", rating = ContentRating.Mature))

        assertEquals(listOf("gone"), buildHistory(historyInputs(records, rules = signedOut, actions = hideMature)).titles())
    }

    @Test
    fun `hidden titles are not counted in any pill or count`() {
        val records =
            listOf(
                rec("shown"),
                rec("hidden", source = "asura", rating = ContentRating.Mature),
                rec("hiddenBook", source = "gutenberg", rating = ContentRating.Mature, novel = true),
            )
        val saved = setOf("asura:hidden", "gutenberg:hiddenBook", "toonily:shown")

        val listing = buildHistory(historyInputs(records, saved = saved, rules = signedOut, actions = hideMature))

        assertEquals(listOf("toonily"), listing.sourcePills.map { it.sourceId })
        assertEquals(1, listing.facetCounts.inLibrary)
        assertEquals(0, listing.facetCounts.notInLibrary)
        assertEquals(1, listing.facetCounts.comics)
        assertEquals(0, listing.facetCounts.novels)
        assertEquals(1, listing.titleCount)
    }

    @Test
    fun `everything hidden reads as nothing read`() {
        val records = listOf(rec("hidden", rating = ContentRating.Mature))

        val listing = buildHistory(historyInputs(records, rules = signedOut, actions = hideMature))

        assertEquals(HistoryEmptyReason.NoHistory, listing.emptyReason)
    }

    @Test
    fun `the rating of the row shown for a title decides and not that of an older chapter`() {
        val unrated = rec("Solo", hoursAgo(1), number = 20.0, rating = null)
        val rated = rec("Solo", hoursAgo(9), number = 2.0, rating = ContentRating.Mature)
        val ratedFurthest = rec("Other", hoursAgo(1), number = 9.0, rating = ContentRating.Mature)
        val unratedOlder = rec("Other", hoursAgo(9), number = 1.0, rating = null)

        val titles =
            buildHistory(
                historyInputs(listOf(unrated, rated, ratedFurthest, unratedOlder), rules = signedOut, actions = hideMature),
            ).titles()

        assertEquals(listOf("Solo"), titles)
    }

    @Test
    fun `a title the rules hide is hidden whatever the search or a facet shows`() {
        val records = listOf(rec("secret", rating = ContentRating.Mature), rec("plain"))

        val listing = buildHistory(historyInputs(records, rules = signedOut, actions = hideMature, search = "secret"))

        assertEquals(HistoryEmptyReason.NoMatches, listing.emptyReason)
    }

    @Test
    fun `the rules never change the records they were given`() {
        val records = listOf(rec("secret", rating = ContentRating.Mature), rec("plain"))
        val before = records.toList()

        buildHistory(historyInputs(records, rules = signedOut))

        assertEquals(before, records)
    }

    // The reader's own titles and covers

    @Test
    fun `a display title the reader gave is the title of the row and the search finds it`() {
        val records = listOf(rec("Solo", hoursAgo(1)), rec("Other", hoursAgo(2)))
        val titles = TitleOverrides().setDetails(seriesOf("Solo"), "Zebra Tale", null, now = 1)

        val shown = buildHistory(historyInputs(records, titles = titles))
        val byNew = buildHistory(historyInputs(records, titles = titles, search = "zebra"))
        val byOld = buildHistory(historyInputs(records, titles = titles, search = "solo"))

        assertEquals(listOf("Zebra Tale", "Other"), shown.titles())
        assertEquals(listOf("Zebra Tale"), byNew.titles())
        assertEquals(listOf("Zebra Tale"), byOld.titles())
    }

    @Test
    fun `a custom cover replaces the cover of the row`() {
        val record = rec("Solo", hoursAgo(1), cover = "https://cdn.example.com/solo.jpg")

        val row = buildHistory(historyInputs(listOf(record), covers = mapOf("toonily:Solo" to "file:///covers/mine.jpg"))).rows().single()

        assertEquals("file:///covers/mine.jpg", row.cover?.url)
    }
}
