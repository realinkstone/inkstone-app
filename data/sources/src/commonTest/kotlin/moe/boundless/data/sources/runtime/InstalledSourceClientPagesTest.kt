package moe.boundless.data.sources.runtime

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.model.ChapterContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The pages of a chapter: the cache in front of the source, the refresh behind the reader, and the fallback headers. */
@OptIn(ExperimentalCoroutinesApi::class)
class InstalledSourceClientPagesTest {
    private val fresh = """{"pages":["https://cdn.example/new-1.jpg"],"referer":"https://site.example"}"""
    private val freshContent =
        ChapterContent(listOf("https://cdn.example/new-1.jpg"), mapOf("Referer" to "https://site.example"), null)
    private val cachedContent = ChapterContent(listOf("https://cdn.example/old-1.jpg"), null, null)
    private val novelFresh = """{"pages":[],"text":"New text."}"""
    private val freshNovel = ChapterContent(emptyList(), null, "New text.")
    private val cachedNovel = ChapterContent(emptyList(), null, "Old text.")
    private val unreadable = AppError.Parse("Ext Source returned something the app cannot read for getChapterDetails.")

    @Test
    fun `pages are asked of the source when the cache has none`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved(fresh) })

            val content = h.client.chapterPages("m1", "c1").value()

            assertEquals(freshContent, content)
            val (method, args) = h.engine.calls.single()
            assertEquals("getChapterDetails", method)
            assertEquals(listOf(JsonPrimitive("m1"), JsonPrimitive("c1")), args)
            assertEquals(listOf(Triple("ext", "m1", "c1")), h.cache.reads)
        }

    @Test
    fun `a fetched chapter is written to the cache behind the caller`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved(fresh) })

            h.client.chapterPages("m1", "c1")
            assertTrue(h.cache.writes.isEmpty())
            runCurrent()

            assertEquals(listOf(Triple("ext", "m1", "c1") to freshContent), h.cache.writes)
        }

    @Test
    fun `a cached chapter is served without asking the source`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved(fresh) })
            h.cache.seed("ext", "m1", "c1", cachedContent)

            val content = h.client.chapterPages("m1", "c1").value()
            runCurrent()

            assertEquals(cachedContent, content)
            assertTrue(h.engine.calls.isEmpty())
            assertTrue(h.cache.writes.isEmpty())
        }

    @Test
    fun `a stale comic list is asked of the source first and the answer is kept`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved(fresh) }, cache = FakeChapterContentCache(stale = true))
            h.cache.seed("ext", "m1", "c1", cachedContent)

            val content = h.client.chapterPages("m1", "c1").value()
            runCurrent()

            assertEquals(freshContent, content)
            assertEquals(1, h.engine.calls.size)
            assertEquals(listOf(Triple("ext", "m1", "c1") to freshContent), h.cache.writes)
        }

    @Test
    fun `a stale comic list answers when the source cannot and says so as a warning`() =
        runTest {
            val stale = FakeChapterContentCache(stale = true)
            val h = ClientHarness(this, respond = { _, _ -> failed("Ext Source failed: down") }, cache = stale)
            h.cache.seed("ext", "m1", "c1", cachedContent)

            assertEquals(cachedContent, h.client.chapterPages("m1", "c1").value())
            runCurrent()

            val entry = h.log.entries.single()
            assertEquals(LogLevel.Warning, entry.level)
            assertEquals("""Extension "ext".chapterPages kept the cached list: Ext Source failed: down""", entry.message)
            assertTrue(h.cache.writes.isEmpty())
        }

    @Test
    fun `a stale comic list answers when the source call throws`() =
        runTest {
            val stale = FakeChapterContentCache(stale = true)
            val h = ClientHarness(this, respond = { _, _ -> throw IllegalStateException("engine broke") }, cache = stale)
            h.cache.seed("ext", "m1", "c1", cachedContent)

            assertEquals(cachedContent, h.client.chapterPages("m1", "c1").value())
            runCurrent()

            val entry = h.log.entries.single()
            assertEquals(LogLevel.Warning, entry.level)
            assertEquals("""Extension "ext".chapterPages kept the cached list: engine broke""", entry.message)
        }

    @Test
    fun `a stale novel chapter is served at once and refreshed behind the reader`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved(novelFresh) }, cache = FakeChapterContentCache(stale = true))
            h.cache.seed("ext", "m1", "c1", cachedNovel)

            val content = h.client.chapterPages("m1", "c1").value()

            assertEquals(cachedNovel, content)
            assertTrue(h.engine.calls.isEmpty())
            runCurrent()
            assertEquals(1, h.engine.calls.size)
            assertEquals(listOf(Triple("ext", "m1", "c1") to freshNovel), h.cache.writes)
        }

    @Test
    fun `a failed refresh of a novel keeps the answer and is logged as a warning`() =
        runTest {
            val stale = FakeChapterContentCache(stale = true)
            val h = ClientHarness(this, respond = { _, _ -> failed("Ext Source failed: down") }, cache = stale)
            h.cache.seed("ext", "m1", "c1", cachedNovel)

            assertEquals(cachedNovel, h.client.chapterPages("m1", "c1").value())
            runCurrent()

            val entry = h.log.entries.single()
            assertEquals(LogLevel.Warning, entry.level)
            assertEquals("""Extension "ext".chapterPages refresh failed: Ext Source failed: down""", entry.message)
            assertTrue(h.cache.writes.isEmpty())
        }

    @Test
    fun `a refresh of a novel that throws is logged as a warning and never crashes`() =
        runTest {
            val stale = FakeChapterContentCache(stale = true)
            val h = ClientHarness(this, respond = { _, _ -> throw IllegalStateException("engine broke") }, cache = stale)
            h.cache.seed("ext", "m1", "c1", cachedNovel)

            assertEquals(cachedNovel, h.client.chapterPages("m1", "c1").value())
            runCurrent()

            val entry = h.log.entries.single()
            assertEquals(LogLevel.Warning, entry.level)
            assertEquals("""Extension "ext".chapterPages refresh failed: engine broke""", entry.message)
        }

    @Test
    fun `the refresh of a novel ends with the background scope`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved(novelFresh) }, cache = FakeChapterContentCache(stale = true))
            h.cache.seed("ext", "m1", "c1", cachedNovel)

            h.client.chapterPages("m1", "c1")
            h.background.cancel()
            runCurrent()

            assertTrue(h.engine.calls.isEmpty())
            assertTrue(h.cache.writes.isEmpty())
        }

    @Test
    fun `bypassing the cache asks the source and never reads it`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved(fresh) })
            h.cache.seed("ext", "m1", "c1", cachedContent)

            val content = h.client.chapterPages("m1", "c1", bypassCache = true).value()
            runCurrent()

            assertEquals(freshContent, content)
            assertTrue(h.cache.reads.isEmpty())
            assertEquals(listOf(Triple("ext", "m1", "c1") to freshContent), h.cache.writes)
        }

    @Test
    fun `a cache that cannot be read is a miss and is logged`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved(fresh) })
            h.cache.failRead = IllegalStateException("disk full")

            assertEquals(freshContent, h.client.chapterPages("m1", "c1").value())

            val entry = h.log.entries.single()
            assertEquals(LogLevel.Warning, entry.level)
            assertEquals("""Extension "ext".chapterPages could not read its cache: disk full""", entry.message)
        }

    @Test
    fun `a cache that cannot be written keeps the answer and is logged`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved(fresh) })
            h.cache.failWrite = IllegalStateException("read only")

            assertEquals(freshContent, h.client.chapterPages("m1", "c1").value())
            runCurrent()

            val entry = h.log.entries.single()
            assertEquals(LogLevel.Warning, entry.level)
            assertEquals("""Extension "ext".chapterPages could not be cached: read only""", entry.message)
        }

    @Test
    fun `a failed fetch is not cached and comes back as it is`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> failed("down") })

            assertEquals(AppError.Source("down"), h.client.chapterPages("m1", "c1").error())
            runCurrent()

            assertTrue(h.cache.writes.isEmpty())
            assertTrue(h.log.entries.isEmpty())
        }

    @Test
    fun `pages that are not readable are a parse failure and are not cached`() =
        runTest {
            for (answer in listOf("""{"pages":"x"}""", "[]", "5")) {
                val h = ClientHarness(this, respond = { _, _ -> resolved(answer) })

                assertEquals(unreadable, h.client.chapterPages("m", "c").error(), answer)
                runCurrent()
                assertTrue(h.cache.writes.isEmpty())
            }
            val nothing = ClientHarness(this, respond = { _, _ -> resolvedNothing() })
            assertEquals(unreadable, nothing.client.chapterPages("m", "c").error())
        }

    @Test
    fun `pages without headers take the headers known for the first page origin`() =
        runTest {
            val known = mapOf("https://cdn.example" to mapOf("Authorization" to "Basic abc"))
            val answer = """{"pages":["https://cdn.example/1.jpg","https://other.example/2.jpg"]}"""
            val h = ClientHarness(this, respond = { _, _ -> resolved(answer) }, headersByOrigin = known)

            val content = h.client.chapterPages("m", "c").value()
            runCurrent()

            assertEquals(mapOf("Authorization" to "Basic abc"), content.headers)
            assertEquals(
                content,
                h.cache.writes
                    .single()
                    .second,
            )
        }

    @Test
    fun `pages that declare headers do not take a fallback`() =
        runTest {
            val known = mapOf("https://cdn.example" to mapOf("Authorization" to "Basic abc"))
            val answer = """{"pages":["https://cdn.example/1.jpg"],"headers":{"X":"1"}}"""
            val h = ClientHarness(this, respond = { _, _ -> resolved(answer) }, headersByOrigin = known)

            assertEquals(
                mapOf("X" to "1"),
                h.client
                    .chapterPages("m", "c")
                    .value()
                    .headers,
            )
        }

    @Test
    fun `a chapter with no pages or an unusable first page takes no fallback`() =
        runTest {
            val known = mapOf("https://cdn.example" to mapOf("Authorization" to "Basic abc"))
            for (answer in listOf("""{"pages":[],"text":"body"}""", """{"pages":["/relative/1.jpg"]}""")) {
                val h = ClientHarness(this, respond = { _, _ -> resolved(answer) }, headersByOrigin = known)

                assertEquals(
                    null,
                    h.client
                        .chapterPages("m", "c")
                        .value()
                        .headers,
                    answer,
                )
            }
        }

    @Test
    fun `a novel chapter keeps its text`() =
        runTest {
            val h = ClientHarness(this, respond = { _, _ -> resolved("""{"pages":[],"text":"Once upon a time"}""") })

            assertEquals(ChapterContent(emptyList(), null, "Once upon a time"), h.client.chapterPages("m", "c").value())
        }
}
