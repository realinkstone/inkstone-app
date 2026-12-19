package moe.boundless.data.sources.catalog

import kotlinx.coroutines.test.runTest
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.catalog.CatalogAlias
import moe.boundless.core.model.catalog.CatalogFolding
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.state.ImmediateDispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** The merged catalogue over the production schema: grouping, paging, filters, ranks and the cap. */
class SqlCatalogStoreTest {
    private val database = BoundlessDatabase(createInMemoryDriver())
    private val clock = FakeClock()
    private val store = SqlCatalogStore(database, ImmediateDispatchers, InMemoryErrorLog(), clock)
    private val all = setOf("a", "b", "c")

    private fun manga(
        id: String,
        title: String,
        chapters: Int? = null,
        tags: List<String> = emptyList(),
        medium: SourceMedium? = null,
        image: String? = "https://x.test/$id.jpg",
    ) = SourceManga(
        mangaId = id,
        title = title,
        image = image,
        headers = null,
        summary = null,
        tags = tags,
        chapterCount = chapters,
        completed = false,
        publisher = null,
        status = null,
        contentRating = null,
        medium = medium,
        author = null,
        communityRating = null,
        volumesId = null,
    )

    @Test
    fun `one work from two sources is one group`() =
        runTest {
            store.record("a", listOf(manga("1", "Solo Leveling", 100), manga("2", "Tower of God")), SourceMedium.Comics)
            store.record("b", listOf(manga("9", "SOLO LEVELING", 180)), SourceMedium.Comics)

            assertEquals(2, store.count(CatalogFilter(all)))
            val entries = CatalogFolding.fold(store.page(CatalogFilter(all), CatalogSort.Name, 0, 10), listOf("a", "b"))
            assertEquals(listOf(2, 1), entries.map { it.sourceCount })
            assertEquals(180, entries.first().chapterCount)
        }

    @Test
    fun `a page never splits a group and the offset moves by groups`() =
        runTest {
            store.record("a", listOf(manga("1", "Alpha One"), manga("2", "Beta Two"), manga("3", "Gamma Three")), SourceMedium.Comics)
            store.record("b", listOf(manga("1", "Alpha One"), manga("2", "Beta Two")), SourceMedium.Comics)

            val first = store.page(CatalogFilter(all), CatalogSort.Name, 0, 2)
            val second = store.page(CatalogFilter(all), CatalogSort.Name, 2, 2)

            assertEquals(4, first.size)
            assertEquals(listOf("Gamma Three"), second.map { it.title })
        }

    @Test
    fun `sources outside the filter are not shown`() =
        runTest {
            store.record("a", listOf(manga("1", "Solo Leveling")), SourceMedium.Comics)
            store.record("b", listOf(manga("9", "Solo Leveling")), SourceMedium.Comics)

            val copies = store.page(CatalogFilter(setOf("a")), CatalogSort.Name, 0, 10)

            assertEquals(listOf("a"), copies.map { it.series.sourceId })
            assertEquals(0, store.count(CatalogFilter(emptySet())))
        }

    @Test
    fun `search folds like titles and tags filter by name`() =
        runTest {
            store.record(
                "a",
                listOf(manga("1", "The Solo-Leveling", tags = listOf("Action")), manga("2", "Romance Dawn", tags = listOf("Romance"))),
                SourceMedium.Comics,
            )

            assertEquals(1, store.count(CatalogFilter(all, query = "solo leveling")))
            assertEquals(1, store.count(CatalogFilter(all, tag = "romance")))
            assertEquals(0, store.count(CatalogFilter(all, query = "100%")))
        }

    @Test
    fun `the kind filter keeps unknown titles and drops the other kind`() =
        runTest {
            store.record("a", listOf(manga("1", "Comic Book")), SourceMedium.Comics)
            store.record("b", listOf(manga("2", "Novel Book")), SourceMedium.Novel)
            store.record("c", listOf(manga("3", "Either Book")), SourceMedium.Both)

            assertEquals(2, store.count(CatalogFilter(all, medium = SourceMedium.Comics)))
            assertEquals(2, store.count(CatalogFilter(all, medium = SourceMedium.Novel)))
        }

    @Test
    fun `a page asked for comics does not bring back the novel of the same name`() =
        runTest {
            store.record("a", listOf(manga("1", "Omniscient Reader")), SourceMedium.Comics)
            store.record("b", listOf(manga("2", "Omniscient Reader")), SourceMedium.Novel)

            val copies = store.page(CatalogFilter(all, medium = SourceMedium.Comics), CatalogSort.Name, 0, 10)

            assertEquals(listOf("a"), copies.map { it.series.sourceId })
        }

    @Test
    fun `titles that sort alike page without a repeat or a gap`() =
        runTest {
            // The sequel marker is not part of the sort key, so these tie on it and differ only by group.
            store.record(
                "a",
                listOf(manga("1", "Overlord"), manga("2", "Overlord Season 2"), manga("3", "Overlord Season 3")),
                SourceMedium.Comics,
            )

            val seen = (0..2).flatMap { store.page(CatalogFilter(all), CatalogSort.Name, it, 1) }.map { it.series.mangaId }

            assertEquals(setOf("1", "2", "3"), seen.toSet())
            assertEquals(3, seen.size)
        }

    @Test
    fun `top tags are counted again after a write`() =
        runTest {
            store.record("a", listOf(manga("1", "Kiss", tags = listOf("Romance"))), SourceMedium.Comics)
            assertEquals(listOf("Romance" to 1), store.topTags(all, 5))

            store.record("a", listOf(manga("2", "Hug", tags = listOf("Romance"))), SourceMedium.Comics)

            assertEquals(listOf("Romance" to 2), store.topTags(all, 5))
        }

    @Test
    fun `a fresh first page replaces the latest ranks`() =
        runTest {
            store.record("a", listOf(manga("1", "Old Top"), manga("2", "Old Second")), SourceMedium.Comics, CatalogFeed.Latest, true)
            store.record("a", listOf(manga("3", "New Top")), SourceMedium.Comics, CatalogFeed.Latest, true)

            val copies = store.page(CatalogFilter(all), CatalogSort.Latest, 0, 10)

            assertEquals("New Top", copies.first().title)
            assertEquals(0, copies.first().latestRank)
            assertTrue(copies.drop(1).all { it.latestRank == null })
        }

    @Test
    fun `a later page without a cover keeps the cover it had`() =
        runTest {
            store.record("a", listOf(manga("1", "Solo Leveling", 10, listOf("Action"))), SourceMedium.Comics)
            clock.advance(1.minutes)
            store.record("a", listOf(manga("1", "Solo Leveling", null, emptyList(), image = null)), SourceMedium.Comics)

            val copy = store.copiesOf(SeriesRef("a", "1"), "Solo Leveling").single()
            assertEquals("https://x.test/1.jpg", copy.image)
            assertEquals(10, copy.chapterCount)
            assertEquals(listOf("Action"), copy.tags)
        }

    @Test
    fun `copies of a title never seen are found by its name`() =
        runTest {
            store.record("b", listOf(manga("9", "Solo Leveling")), SourceMedium.Comics)

            val copies = store.copiesOf(SeriesRef("a", "1"), "solo leveling")

            assertEquals(listOf(SeriesRef("b", "9")), copies.map { it.series })
        }

    @Test
    fun `top tags count works not copies`() =
        runTest {
            store.record(
                "a",
                listOf(manga("1", "Solo Leveling", tags = listOf("Action")), manga("2", "Kiss", tags = listOf("Romance"))),
                SourceMedium.Comics,
            )
            store.record("b", listOf(manga("9", "Solo Leveling", tags = listOf("action"))), SourceMedium.Comics)

            assertEquals(listOf("Action" to 1, "Romance" to 1), store.topTags(all, 5))
        }

    @Test
    fun `removed sources leave nothing behind`() =
        runTest {
            store.record("a", listOf(manga("1", "Solo Leveling")), SourceMedium.Comics)
            store.record("b", listOf(manga("9", "Tower of God")), SourceMedium.Comics)

            store.keepOnly(setOf("b"))

            assertEquals(0, store.count(CatalogFilter(setOf("a"))))
            assertEquals(1, store.count(CatalogFilter(setOf("b"))))
        }

    @Test
    fun `the tag table is written with the title and drives top tags`() =
        runTest {
            store.record("a", listOf(manga("1", "Kiss", tags = listOf("Romance", " Drama "))), SourceMedium.Comics)

            assertEquals(2L, database.catalogTagEntityQueries.tagRowCount().executeAsOne())
            assertEquals(listOf("Drama" to 1, "Romance" to 1), store.topTags(all, 5))
            // A later page that gives other tags replaces the title's tags.
            store.record("a", listOf(manga("1", "Kiss", tags = listOf("Action"))), SourceMedium.Comics)
            assertEquals(listOf("Action" to 1), store.topTags(all, 5))
        }

    @Test
    fun `genre pages join the tag table and count the works`() =
        runTest {
            store.record(
                "a",
                listOf(manga("1", "Kiss", tags = listOf("Romance")), manga("2", "Fight", tags = listOf("Action"))),
                SourceMedium.Comics,
            )
            store.record("b", listOf(manga("9", "KISS", tags = listOf("romance"))), SourceMedium.Comics)

            val filter = CatalogFilter(all, tag = "Romance")

            assertEquals(1, store.count(filter))
            assertEquals(listOf("a", "b"), store.page(filter, CatalogSort.Name, 0, 10).map { it.series.sourceId })
            assertEquals(0, store.count(filter.copy(sources = setOf("c"))))
        }

    @Test
    fun `tags of titles saved before the tag table are read from their json once`() =
        runTest {
            database.catalogTitleEntityQueries.insertIfNew(
                "a",
                "1",
                "Old Kiss",
                null,
                null,
                null,
                null,
                null,
                null,
                "[\"Romance\"]",
                "oldkiss",
                "old kiss",
                null,
                null,
                1L,
            )
            assertEquals(0L, database.catalogTagEntityQueries.tagRowCount().executeAsOne())

            assertEquals(listOf("Romance" to 1), store.topTags(all, 5))
            assertEquals(1L, database.catalogTagEntityQueries.tagRowCount().executeAsOne())
        }

    @Test
    fun `a page counts the titles it brings that a pass has not seen`() =
        runTest {
            val page = listOf(manga("1", "One"), manga("2", "Two"))
            assertEquals(2, store.record("a", page, SourceMedium.Comics, newSince = 0L))

            clock.advance(1.minutes)
            val after = clock.now().toEpochMilliseconds()
            assertEquals(2, store.record("a", page, SourceMedium.Comics, newSince = after))
            assertEquals(0, store.record("a", page, SourceMedium.Comics, newSince = after))
            assertEquals(1, store.record("a", page + manga("3", "Three"), SourceMedium.Comics, newSince = after))
        }

    @Test
    fun `equal ranks order by newest seen and then a stable hash not by title`() =
        runTest {
            for ((index, id) in listOf("a", "b", "c").withIndex()) {
                clock.advance(1.minutes)
                store.record(id, listOf(manga("$index", "Title ${'Z' - index}")), SourceMedium.Comics, CatalogFeed.Latest, true)
            }

            val titles = store.page(CatalogFilter(all), CatalogSort.Latest, 0, 10).map { it.title }

            assertEquals(listOf("Title X", "Title Y", "Title Z"), titles)
        }

    @Test
    fun `crawl rows are kept and the rows of a removed source go`() =
        runTest {
            store.saveCrawl(CrawlRow("a", "all", cursor = "{\"p\":2}", pages = 2, passStartedAt = 5, lastPageAt = 6))
            store.saveCrawl(CrawlRow("b", CrawlRow.FIRST_PAGES, failures = 2, retryAt = 9))
            store.record("a", listOf(manga("1", "One", tags = listOf("Action"))), SourceMedium.Comics)

            assertEquals(2, store.crawlRows().size)
            assertEquals(2, store.crawlRows().first { it.sourceId == "a" }.pages)

            store.keepOnly(setOf("b"))

            assertEquals(listOf("b"), store.crawlRows().map { it.sourceId })
            assertEquals(0L, database.catalogTagEntityQueries.tagRowCount().executeAsOne())
        }

    @Test
    fun `clearing the catalogue clears titles tags and the crawl`() =
        runTest {
            store.saveCrawl(CrawlRow("a", "all", pages = 1))
            store.record("a", listOf(manga("1", "One", tags = listOf("Action"))), SourceMedium.Comics)

            store.clear()

            assertEquals(0, store.size())
            assertTrue(store.crawlRows().isEmpty())
            assertEquals(0L, database.catalogTagEntityQueries.tagRowCount().executeAsOne())
        }

    private fun small() = SqlCatalogStore(database, ImmediateDispatchers, InMemoryErrorLog(), clock, maxRows = 10, trimEvery = 1)

    @Test
    fun `a full catalogue trims sources not installed then unranked titles oldest first`() =
        runTest {
            val capped = small()
            capped.record("a", (1..4).map { manga("r$it", "Ranked $it") }, SourceMedium.Comics, CatalogFeed.Latest, true)
            clock.advance(1.minutes)
            capped.record("b", (1..4).map { manga("u$it", "Plain $it") }, SourceMedium.Comics)
            capped.keepOnly(setOf("a", "b"))
            clock.advance(1.minutes)
            capped.record("x", (1..3).map { manga("x$it", "Gone $it", tags = listOf("Action")) }, SourceMedium.Comics)

            // 11 rows over a cap of 10: down to 9, and the two that go are the uninstalled source's.
            assertEquals(9, capped.size())
            assertEquals(1, capped.count(CatalogFilter(setOf("x"))))

            clock.advance(1.minutes)
            capped.record("b", (5..7).map { manga("u$it", "Plain $it") }, SourceMedium.Comics)

            // 12 rows: the last uninstalled one, then the oldest unranked of b. Every ranked title stays.
            assertEquals(9, capped.size())
            assertEquals(0, capped.count(CatalogFilter(setOf("x"))))
            assertEquals(4, capped.count(CatalogFilter(setOf("a"))))
            val kept = capped.page(CatalogFilter(setOf("b")), CatalogSort.Name, 0, 20).map { it.series.mangaId }.toSet()
            assertTrue("u1" !in kept && "u2" !in kept, "kept $kept")
            assertTrue("u7" in kept)
            assertEquals(0L, database.catalogTagEntityQueries.tagRowCount().executeAsOne())
        }

    @Test
    fun `when every title is ranked the oldest seen go`() =
        runTest {
            val capped = small()
            for (id in listOf("a", "b", "c")) {
                clock.advance(1.minutes)
                capped.record(id, (1..4).map { manga("$id$it", "Title $id $it") }, SourceMedium.Comics, CatalogFeed.Latest, true)
            }

            // 12 rows over a cap of 10: down to 9, all of it from the source seen first.
            assertEquals(9, capped.size())
            assertEquals(1, capped.count(CatalogFilter(setOf("a"))))
            assertEquals(4, capped.count(CatalogFilter(setOf("b"))))
            assertEquals(4, capped.count(CatalogFilter(setOf("c"))))
        }

    @Test
    fun `the cap is checked every few pages and not with each one`() =
        runTest {
            val lazy = SqlCatalogStore(database, ImmediateDispatchers, InMemoryErrorLog(), clock, maxRows = 3, trimEvery = 3)
            // The first page checks, then the next two do not.
            lazy.record("a", listOf(manga("1", "One")), SourceMedium.Comics)
            lazy.record("a", (2..5).map { manga("$it", "Title $it") }, SourceMedium.Comics)
            lazy.record("a", listOf(manga("6", "Six")), SourceMedium.Comics)
            assertEquals(6, lazy.size())

            lazy.record("a", listOf(manga("7", "Seven")), SourceMedium.Comics)
            assertTrue(lazy.size() <= 3)
        }

    private fun alias(
        from: String,
        to: String,
        record: String = "AniList:1",
    ) = CatalogAlias(from, to, record)

    @Test
    fun `a learned alias joins the titles of two names into one work`() =
        runTest {
            store.record("a", listOf(manga("1", "Omniscient Reader", 200)), SourceMedium.Comics)
            store.record("b", listOf(manga("2", "Omniscient Reader's Viewpoint", 550)), SourceMedium.Comics)
            assertEquals(2, store.count(CatalogFilter(all)))
            val before = store.writes

            val changed = store.learnAlias(alias("omniscientreader", "omniscientreadersviewpoint"), novel = false)

            assertTrue(changed)
            assertTrue(store.writes > before)
            assertEquals(1, store.count(CatalogFilter(all)))
            val entry = CatalogFolding.fold(store.page(CatalogFilter(all), CatalogSort.Name, 0, 10), listOf("a", "b")).single()
            assertEquals(2, entry.sourceCount)
            assertEquals(550, entry.chapterCount)
        }

    @Test
    fun `a page recorded after an alias is keyed by it`() =
        runTest {
            store.learnAlias(alias("omniscientreader", "omniscientreadersviewpoint"), novel = false)

            store.record("a", listOf(manga("1", "Omniscient Reader")), SourceMedium.Comics)
            store.record("b", listOf(manga("2", "Omniscient Reader's Viewpoint")), SourceMedium.Comics)

            assertEquals(1, store.count(CatalogFilter(all)))
        }

    @Test
    fun `an alias keeps the editions and the sequel of the title it renames`() =
        runTest {
            store.record(
                "a",
                listOf(manga("1", "Omniscient Reader"), manga("2", "Omniscient Reader (Official Colored)")),
                SourceMedium.Comics,
            )
            store.record(
                "b",
                listOf(manga("3", "Omniscient Reader's Viewpoint"), manga("4", "Omniscient Reader's Viewpoint (Official Colored)")),
                SourceMedium.Comics,
            )

            store.learnAlias(alias("omniscientreader", "omniscientreadersviewpoint"), novel = false)

            assertEquals(2, store.count(CatalogFilter(all)), "the plain work and its colored edition are still two")
        }

    @Test
    fun `a comic alias leaves a novel of that name alone`() =
        runTest {
            store.record("a", listOf(manga("1", "Omniscient Reader")), SourceMedium.Comics)
            store.record("n", listOf(manga("2", "Omniscient Reader")), SourceMedium.Novel)
            store.record("b", listOf(manga("3", "Omniscient Reader's Viewpoint")), SourceMedium.Comics)

            store.learnAlias(alias("omniscientreader", "omniscientreadersviewpoint"), novel = false)

            val copies = store.page(CatalogFilter(setOf("a", "b", "n")), CatalogSort.Name, 0, 10)
            val novel = copies.first { it.series.sourceId == "n" }
            val comics = copies.filter { it.series.sourceId != "n" }
            assertEquals(1, comics.map { it.groupKey }.toSet().size)
            assertTrue(novel.groupKey != comics.first().groupKey, "the novel keeps the key of its own words")
        }

    @Test
    fun `an alias that is already known or goes in a circle changes nothing`() =
        runTest {
            store.record("a", listOf(manga("1", "Alpha Words"), manga("2", "Beta Words")), SourceMedium.Comics)

            assertTrue(store.learnAlias(alias("alphawords", "betawords"), novel = false))
            assertEquals(false, store.learnAlias(alias("alphawords", "betawords"), novel = false), "learned once")
            assertEquals(false, store.learnAlias(alias("alphawords", "gammawords"), novel = false), "a name keeps its first alias")
            assertEquals(false, store.learnAlias(alias("betawords", "alphawords"), novel = false), "no circle")
            assertEquals(1, store.count(CatalogFilter(all)))
        }

    @Test
    fun `a chain of names is one step`() =
        runTest {
            store.record(
                "a",
                listOf(manga("1", "Alpha Name"), manga("2", "Beta Name"), manga("3", "Gamma Name")),
                SourceMedium.Comics,
            )

            store.learnAlias(alias("alphaname", "betaname"), novel = false)
            store.learnAlias(alias("betaname", "gammaname"), novel = false)

            assertEquals(1, store.count(CatalogFilter(all)), "all three are one work once the last link is learned")
        }

    @Test
    fun `an alias survives the catalogue being cleared and still keys what is crawled again`() =
        runTest {
            store.record("a", listOf(manga("1", "Omniscient Reader")), SourceMedium.Comics)
            store.learnAlias(alias("omniscientreader", "omniscientreadersviewpoint"), novel = false)

            store.clear()
            store.record("a", listOf(manga("1", "Omniscient Reader")), SourceMedium.Comics)
            store.record("b", listOf(manga("2", "Omniscient Reader's Viewpoint")), SourceMedium.Comics)

            assertEquals(1, store.count(CatalogFilter(all)))
        }

    @Test
    fun `a name asked is remembered with whether a database knew it`() =
        runTest {
            assertEquals(null, store.askedAbout("omniscientreader", novel = false))

            store.rememberAsked("omniscientreader", novel = false, found = false)
            val first = store.askedAbout("omniscientreader", novel = false)!!
            assertEquals(false, first.found)

            clock.advance(5.minutes)
            store.rememberAsked("omniscientreader", novel = false, found = true)
            val second = store.askedAbout("omniscientreader", novel = false)!!

            assertEquals(true, second.found)
            assertTrue(second.askedAt > first.askedAt)
            assertEquals(null, store.askedAbout("omniscientreader", novel = true), "a novel's name is its own question")
        }

    @Test
    fun `a title of its own is never renamed`() =
        runTest {
            store.record("a", listOf(manga("1", "Ab")), SourceMedium.Comics)
            store.record("b", listOf(manga("1", "Ab")), SourceMedium.Comics)

            store.learnAlias(alias("ab", "something"), novel = false)

            assertEquals(2, store.count(CatalogFilter(all)), "two short titles stay two works, as they always did")
        }
}
