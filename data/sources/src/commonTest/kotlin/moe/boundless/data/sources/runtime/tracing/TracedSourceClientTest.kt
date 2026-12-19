package moe.boundless.data.sources.runtime.tracing

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.tracing.TraceNames
import moe.boundless.data.sources.runtime.SourceClient
import moe.boundless.data.sources.runtime.TracedSourceClient
import moe.boundless.data.sources.runtime.sourceManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** The client the traced runtime hands out: one span per call, named for the method, and the inner answer untouched. */
class TracedSourceClientTest {
    private val tracer = RecordingTracer()
    private val inner = ScriptedSourceClient(tracer.events)
    private val client: SourceClient = TracedSourceClient(inner, tracer)

    /** One call per traced method, with the span name the call must open. */
    private class Traced(
        val span: String,
        val call: suspend (SourceClient) -> Outcome<Any?>,
        val fail: (ScriptedSourceClient) -> Unit,
    )

    private val failure = Outcome.Failure(AppError.Source("The source failed."))

    private val everyTracedCall =
        listOf(
            Traced(TraceNames.SOURCE_SEARCH, { it.search(SourceSearchQuery(title = "q")) }, { it.searchResult = failure }),
            Traced(TraceNames.SOURCE_SEARCH_TAGS, { it.searchTags() }, { it.tagsResult = failure }),
            Traced(TraceNames.SOURCE_DETAILS, { it.details("m1") }, { it.detailsResult = failure }),
            Traced(TraceNames.SOURCE_CHAPTERS, { it.chapters("m1") }, { it.chaptersResult = failure }),
            Traced(TraceNames.SOURCE_CHAPTER_DATES, { it.chapterDates("m1") }, { it.datesResult = failure }),
            Traced(TraceNames.SOURCE_PAGES, { it.chapterPages("m1", "c1") }, { it.pagesResult = failure }),
        )

    @Test
    fun `a search runs inside one source search span and returns what the source returned`() =
        runTest {
            val result = client.search(SourceSearchQuery(title = "q"))

            assertEquals(inner.searchResult, result)
            assertEquals(listOf("begin source.search", "work search", "end source.search"), tracer.events)
            assertEquals(listOf("search q"), inner.calls)
        }

    @Test
    fun `a tag call runs inside one source searchTags span and returns what the source returned`() =
        runTest {
            val result = client.searchTags()

            assertEquals(inner.tagsResult, result)
            assertEquals(listOf("begin source.searchTags", "work searchTags", "end source.searchTags"), tracer.events)
        }

    @Test
    fun `a details call runs inside one source details span and returns what the source returned`() =
        runTest {
            val result = client.details("m9")

            assertEquals(inner.detailsResult, result)
            assertEquals(listOf("begin source.details", "work details", "end source.details"), tracer.events)
            assertEquals(listOf("details m9"), inner.calls)
        }

    @Test
    fun `a chapters call runs inside one source chapters span and returns what the source returned`() =
        runTest {
            val result = client.chapters("m9")

            assertEquals(inner.chaptersResult, result)
            assertEquals(listOf("begin source.chapters", "work chapters", "end source.chapters"), tracer.events)
            assertEquals(listOf("chapters m9"), inner.calls)
        }

    @Test
    fun `a chapter dates call runs inside one source chapterDates span and returns what the source returned`() =
        runTest {
            val result = client.chapterDates("m9")

            assertEquals(inner.datesResult, result)
            assertEquals(listOf("begin source.chapterDates", "work chapterDates", "end source.chapterDates"), tracer.events)
            assertEquals(listOf("chapterDates m9"), inner.calls)
        }

    @Test
    fun `a chapter pages call runs inside one source chapterPages span and returns what the source returned`() =
        runTest {
            val result = client.chapterPages("m9", "c3", bypassCache = true)

            assertEquals(inner.pagesResult, result)
            assertEquals(listOf("begin source.chapterPages", "work chapterPages", "end source.chapterPages"), tracer.events)
            assertEquals(listOf("chapterPages m9 c3 true"), inner.calls)
        }

    @Test
    fun `a chapter pages call that does not bypass the cache passes false`() =
        runTest {
            client.chapterPages("m9", "c3")

            assertEquals(listOf("chapterPages m9 c3 false"), inner.calls)
        }

    @Test
    fun `a failing outcome still ends the span and comes back unchanged`() =
        runTest {
            for (traced in everyTracedCall) {
                val log = RecordingTracer()
                val scripted = ScriptedSourceClient(log.events)
                traced.fail(scripted)

                val result = traced.call(TracedSourceClient(scripted, log))

                assertEquals(failure, result, traced.span)
                assertEquals(
                    listOf("begin ${traced.span}", "work ${traced.span.substringAfter("source.")}", "end ${traced.span}"),
                    log.events,
                )
            }
        }

    @Test
    fun `a call that throws still ends the span and the error goes on`() =
        runTest {
            for (traced in everyTracedCall) {
                val log = RecordingTracer()
                val scripted = ScriptedSourceClient(log.events)
                scripted.onCall = { error("the engine broke") }

                assertFailsWith<IllegalStateException>(traced.span) { traced.call(TracedSourceClient(scripted, log)) }

                assertEquals(listOf("begin ${traced.span}", "end ${traced.span}"), log.events)
            }
        }

    @Test
    fun `a cancelled call ends the span`() =
        runTest {
            for (traced in everyTracedCall) {
                val log = RecordingTracer()
                val scripted = ScriptedSourceClient(log.events)
                val gate = CompletableDeferred<Unit>()
                scripted.onCall = { gate.await() }
                val job = launch { traced.call(TracedSourceClient(scripted, log)) }
                yield()
                assertEquals(listOf("begin ${traced.span}"), log.events, "the span was not open while the call waited")

                job.cancelAndJoin()

                assertEquals(listOf("begin ${traced.span}", "end ${traced.span}"), log.events, traced.span)
            }
        }

    @Test
    fun `every call opens a span of its own`() =
        runTest {
            client.search(SourceSearchQuery(title = "q"))
            client.search(SourceSearchQuery(title = "r"))

            assertEquals(
                listOf(
                    "begin source.search",
                    "work search",
                    "end source.search",
                    "begin source.search",
                    "work search",
                    "end source.search",
                ),
                tracer.events,
            )
        }

    @Test
    fun `similar titles are asked of the source and are not traced`() =
        runTest {
            val manga = sourceManga("m1", "action")

            val result = client.similarTo(manga, feed = "popular", limit = 5)

            assertEquals(inner.similarResult, result)
            assertEquals(listOf("similarTo m1 popular 5"), inner.calls)
            assertEquals(listOf("work similarTo"), tracer.events)
        }

    @Test
    fun `the source id and the feeds are the inner clients`() {
        val feeds = listOf(SourceFeed("popular", "Popular"), SourceFeed("recent", "Recent"))
        val scripted = ScriptedSourceClient(tracer.events, sourceId = "alpha", feeds = feeds)

        val traced = TracedSourceClient(scripted, tracer)

        assertEquals("alpha", traced.sourceId)
        assertEquals(feeds, traced.feeds)
        assertEquals(emptyList(), tracer.events)
    }

    @Test
    fun `calls that overlap each get their own span`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            inner.onCall = { gate.await() }
            val first = launch { client.details("a") }
            val second = launch { client.chapters("a") }
            yield()

            assertEquals(listOf("begin source.details", "begin source.chapters"), tracer.events)
            gate.complete(Unit)
            first.join()
            second.join()

            assertEquals(
                setOf("end source.details", "end source.chapters"),
                tracer.events.filter { it.startsWith("end") }.toSet(),
            )
            assertEquals(4, tracer.events.size)
        }
}
