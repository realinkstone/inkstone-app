package moe.boundless.data.sources.runtime

import kotlinx.coroutines.test.runTest
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.state.ImmediateDispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** The kept chapters over the production schema: what comes back, when a copy has aged, and what the caps push out. */
class SqlChapterContentCacheTest {
    private val driver = createInMemoryDriver()
    private val database = BoundlessDatabase(driver)
    private val clock = FakeClock()

    private fun cache(
        maxBytes: Long = ChapterContentPolicy.MAX_BYTES,
        maxRows: Long = ChapterContentPolicy.MAX_ROWS,
    ) = SqlChapterContentCache(database, ImmediateDispatchers, clock, InMemoryErrorLog(), maxBytes, maxRows)

    private fun comic(vararg pages: String) = ChapterContent(pages.toList(), mapOf("Referer" to "https://x.test"), null)

    private fun novel(text: String) = ChapterContent(emptyList(), null, text)

    @Test
    fun `a chapter comes back whole`() =
        runTest {
            val cache = cache()
            val content =
                ChapterContent(listOf("https://a/1.jpg", "https://a/2.jpg"), mapOf("Referer" to "https://a"), null, scrambled = true)

            cache.write("src", "m1", "c1", content)

            assertEquals(content, cache.read("src", "m1", "c1")?.content)
        }

    @Test
    fun `per page headers and recipes come back`() =
        runTest {
            val cache = cache()
            val content =
                ChapterContent(
                    listOf("https://a/1.jpg"),
                    null,
                    null,
                    pageRecipes = mapOf("https://a/1.jpg" to "r"),
                    pageHeaders = mapOf("https://a/1.jpg" to mapOf("Referer" to "https://a")),
                )

            cache.write("src", "m1", "c1", content)

            assertEquals(content, cache.read("src", "m1", "c1")?.content)
        }

    @Test
    fun `a title saved by the library is not counted against the cap and the new row survives`() =
        runTest {
            val cache = cache()
            repeat(3_001) { save("src", "lib$it") }
            cache.writeChapters("src", "fresh", "[1]")

            assertNotNull(cache.readSnapshot("src", "fresh"))
        }

    @Test
    fun `a novel's text comes back whole`() =
        runTest {
            val cache = cache()
            val text = "Chapter 1\n\nIt was a dark night. “Quoted” 😀 and 中文."

            cache.write("src", "m1", "c1", novel(text))

            assertEquals(text, cache.read("src", "m1", "c1")?.content?.text)
        }

    @Test
    fun `a chapter that was never kept is a miss`() =
        runTest {
            assertNull(cache().read("src", "m1", "c1"))
        }

    @Test
    fun `a chapter is kept per source title and chapter`() =
        runTest {
            val cache = cache()
            cache.write("a", "m", "c", comic("one"))
            cache.write("b", "m", "c", comic("two"))
            cache.write("a", "n", "c", comic("three"))

            assertEquals(listOf("one"), cache.read("a", "m", "c")?.content?.pages)
            assertEquals(listOf("two"), cache.read("b", "m", "c")?.content?.pages)
            assertEquals(listOf("three"), cache.read("a", "n", "c")?.content?.pages)
        }

    @Test
    fun `a chapter written again replaces the old copy`() =
        runTest {
            val cache = cache()
            cache.write("src", "m", "c", comic("old"))
            cache.write("src", "m", "c", comic("new"))

            assertEquals(listOf("new"), cache.read("src", "m", "c")?.content?.pages)
        }

    @Test
    fun `a comic's page list is fresh for half an hour and then stale but still served`() =
        runTest {
            val cache = cache()
            cache.write("src", "m", "c", comic("p"))

            clock.advance(29.minutes)
            assertFalse(cache.read("src", "m", "c")!!.isStale)
            clock.advance(2.minutes)
            val aged = cache.read("src", "m", "c")
            assertTrue(aged!!.isStale)
            assertEquals(listOf("p"), aged.content.pages)
        }

    @Test
    fun `a novel's text stays fresh far longer than a page list`() =
        runTest {
            val cache = cache()
            cache.write("src", "m", "c", novel("text"))

            clock.advance(11.hours)
            assertFalse(cache.read("src", "m", "c")!!.isStale)
            clock.advance(2.hours)
            assertTrue(cache.read("src", "m", "c")!!.isStale)
        }

    @Test
    fun `a chapter nobody opened for weeks is dropped`() =
        runTest {
            val cache = cache()
            cache.write("src", "m", "c", novel("text"))

            clock.advance(46.days)

            assertNull(cache.read("src", "m", "c"))
            assertEquals(0L, cache.bytes())
        }

    @Test
    fun `opening a chapter keeps it from being dropped as unused`() =
        runTest {
            val cache = cache()
            cache.write("src", "m", "c", novel("text"))

            repeat(5) {
                clock.advance(20.days)
                assertNotNull(cache.read("src", "m", "c"), "still there after ${(it + 1) * 20} days")
            }
        }

    @Test
    fun `the least recently used chapters go when the row cap is passed`() =
        runTest {
            val cache = cache(maxRows = 10)
            for (i in 1..10) {
                cache.write("src", "m", "c$i", comic("p$i"))
                clock.advance(10.minutes)
            }
            cache.read("src", "m", "c1")
            clock.advance(10.minutes)

            cache.write("src", "m", "c11", comic("p11"))

            assertNotNull(cache.read("src", "m", "c1"), "the one just opened stays")
            assertNotNull(cache.read("src", "m", "c11"))
            assertNull(cache.read("src", "m", "c2"), "the least recently used went")
            assertTrue(
                database.chapterContentEntityQueries
                    .totals()
                    .executeAsOne()
                    .rowCount <= 10,
            )
        }

    @Test
    fun `the byte cap trims below itself so the next write does not trim again`() =
        runTest {
            val cache = cache(maxBytes = 4_000)
            val big = "x".repeat(900)
            for (i in 1..6) {
                cache.write("src", "m", "c$i", novel(big))
                clock.advance(1.minutes)
            }

            val bytes = cache.bytes()

            assertTrue(bytes <= 4_000, "held $bytes")
            assertNotNull(cache.read("src", "m", "c6"), "the newest stays")
        }

    @Test
    fun `one chapter bigger than the whole cap is not kept and nothing else is pushed out`() =
        runTest {
            val cache = cache(maxBytes = 2_000)
            cache.write("src", "m", "small", novel("tiny"))

            cache.write("src", "m", "huge", novel("y".repeat(5_000)))

            assertNull(cache.read("src", "m", "huge"))
            assertNotNull(cache.read("src", "m", "small"))
        }

    @Test
    fun `clearing a source forgets only that source`() =
        runTest {
            val cache = cache()
            cache.write("a", "m", "c", comic("one"))
            cache.write("b", "m", "c", comic("two"))

            cache.clearSource("a")

            assertNull(cache.read("a", "m", "c"))
            assertNotNull(cache.read("b", "m", "c"))
        }

    @Test
    fun `clearing everything empties the table and the byte count`() =
        runTest {
            val cache = cache()
            cache.write("a", "m", "c", novel("text"))
            assertTrue(cache.bytes() > 0)

            cache.clear()

            assertEquals(0L, cache.bytes())
            assertNull(cache.read("a", "m", "c"))
        }

    @Test
    fun `a row that cannot be read is a miss and goes`() =
        runTest {
            val cache = cache()
            database.chapterContentEntityQueries.upsert("src", "m", "c", "not json", 8, 1L, 1L)

            assertNull(cache.read("src", "m", "c"))
            assertEquals(0L, cache.bytes())
        }

    @Test
    fun `the details and chapters of a title are kept apart and come back`() =
        runTest {
            val cache = cache()
            assertNull(cache.readSnapshot("src", "m1"))

            cache.writeDetails("src", "m1", """{"title":"T"}""")
            assertEquals("""{"title":"T"}""", cache.readSnapshot("src", "m1")?.detailsJson)
            assertNull(cache.readSnapshot("src", "m1")?.chaptersJson)

            cache.writeChapters("src", "m1", """[{"id":"c1"}]""")
            val kept = cache.readSnapshot("src", "m1")
            assertEquals("""{"title":"T"}""", kept?.detailsJson)
            assertEquals("""[{"id":"c1"}]""", kept?.chaptersJson)
        }

    // The library saves a title when its row exists; only the key matters to the cache.
    private fun save(
        sourceId: String,
        mangaId: String,
    ) {
        database.libraryEntryEntityQueries.insertEntry(
            sourceId,
            mangaId,
            sourceId,
            "Title",
            "title",
            null,
            null,
            null,
            "[]",
            null,
            null,
            null,
            -1L,
            0L,
            0L,
            -1.0,
            0L,
            1L,
            1L,
            0L,
            0L,
            0L,
            null,
            0L,
        )
    }

    @Test
    fun `the list of a title the library saves outlives the least used trim`() =
        runTest {
            val cache = cache()
            save("src", "mine")
            cache.writeChapters("src", "mine", "[1]")
            repeat(3_100) {
                clock.advance(1.minutes)
                cache.writeChapters("src", "other$it", "[2]")
            }

            assertNotNull(cache.readSnapshot("src", "mine"), "the library's copy is never offered to the trim")
            assertNull(cache.readSnapshot("src", "other0"), "a title nobody saved goes first")
        }

    @Test
    fun `the list of a title the library saves outlives the unused period and one nobody saved does not`() =
        runTest {
            val cache = cache()
            save("src", "mine")
            cache.writeChapters("src", "mine", "[1]")
            cache.writeChapters("src", "other", "[2]")

            clock.advance(ChapterContentPolicy.unusedFor + 1.days)

            assertEquals("[1]", cache.readSnapshot("src", "mine")?.chaptersJson)
            assertNull(cache.readSnapshot("src", "other"))
        }

    @Test
    fun `clearing the titles of a source leaves the ones the library saves`() =
        runTest {
            val cache = cache()
            save("src", "mine")
            cache.writeChapters("src", "mine", "[1]")
            cache.writeChapters("src", "other", "[2]")
            cache.writeChapters("else", "x", "[3]")

            cache.clearSnapshots("src")

            assertNotNull(cache.readSnapshot("src", "mine"))
            assertNull(cache.readSnapshot("src", "other"))
            assertNotNull(cache.readSnapshot("else", "x"))
        }

    @Test
    fun `clearing the pages of a source leaves its kept titles`() =
        runTest {
            val cache = cache()
            cache.write("src", "m", "c", comic("one"))
            cache.writeChapters("src", "m", "[1]")

            cache.clearContent("src")

            assertNull(cache.read("src", "m", "c"))
            assertNotNull(cache.readSnapshot("src", "m"))
        }

    @Test
    fun `clear everything empties the cache but not the lists of the titles the library saves`() =
        runTest {
            val cache = cache()
            save("src", "mine")
            cache.writeChapters("src", "mine", "[1]")
            cache.writeChapters("src", "other", "[2]")
            cache.write("src", "mine", "c", comic("one"))

            cache.clear()

            assertNull(cache.read("src", "mine", "c"))
            assertNotNull(cache.readSnapshot("src", "mine"))
            assertNull(cache.readSnapshot("src", "other"))
        }

    @Test
    fun `clearing a source forgets its kept titles`() =
        runTest {
            val cache = cache()
            cache.writeDetails("src", "m1", "{}")
            cache.writeDetails("other", "m2", "{}")

            cache.clearSource("src")

            assertNull(cache.readSnapshot("src", "m1"))
            assertNotNull(cache.readSnapshot("other", "m2"))
        }
}
