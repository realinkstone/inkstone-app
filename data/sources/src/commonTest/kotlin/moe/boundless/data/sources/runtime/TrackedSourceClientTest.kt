package moe.boundless.data.sources.runtime

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterDates
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** A client that answers every call, after [hold] when one is set, or throws [thrown]. */
private class StubClient : SourceClient {
    var hold: CompletableDeferred<Unit>? = null
    var thrown: Exception? = null
    val seen = mutableListOf<String>()
    override val sourceId: String = "stub"
    override val feeds: List<SourceFeed> = listOf(SourceFeed("recent", "Recent"))

    private suspend fun <T> answer(
        name: String,
        value: T,
    ): Outcome<T> {
        seen += name
        hold?.await()
        thrown?.let { throw it }
        return Outcome.Success(value)
    }

    override suspend fun search(query: SourceSearchQuery) = answer("search", SourceSearchPage(emptyList(), null))

    override suspend fun similarTo(
        manga: SourceManga,
        feed: String,
        limit: Int,
    ) = answer("similarTo", emptyList<SourceManga>())

    override suspend fun details(mangaId: String) = answer("details", sourceManga(mangaId))

    override suspend fun chapters(mangaId: String) = answer("chapters", emptyList<SourceChapter>())

    override suspend fun chapterDates(mangaId: String) = answer<ChapterDates?>("chapterDates", null)

    override suspend fun chapterPages(
        mangaId: String,
        chapterId: String,
        bypassCache: Boolean,
    ) = answer("chapterPages", ChapterContent(emptyList(), null, null))
}

/** Every call of the client is announced to the runtime before it starts and after it ends. */
@OptIn(ExperimentalCoroutinesApi::class)
class TrackedSourceClientTest {
    private val events = mutableListOf<String>()
    private val inner = StubClient()
    private val tracked =
        TrackedSourceClient(
            inner,
            begin = { events += "begin" },
            end = { events += "end" },
        )

    @Test
    fun `each call is bracketed by begin and end`() =
        runTest {
            tracked.search(SourceSearchQuery())
            tracked.similarTo(sourceManga("m"))
            tracked.details("m")
            tracked.chapters("m")
            tracked.chapterDates("m")
            tracked.chapterPages("m", "c")

            assertEquals(List(6) { listOf("begin", "end") }.flatten(), events)
            assertEquals(listOf("search", "similarTo", "details", "chapters", "chapterDates", "chapterPages"), inner.seen)
        }

    @Test
    fun `begin runs before the call and end after it`() =
        runTest {
            val order = mutableListOf<String>()
            val ordered =
                TrackedSourceClient(
                    object : SourceClient by inner {
                        override suspend fun chapters(mangaId: String): Outcome<List<SourceChapter>> {
                            order += "call"
                            return Outcome.Success(emptyList())
                        }
                    },
                    begin = { order += "begin" },
                    end = { order += "end" },
                )

            ordered.chapters("m")

            assertEquals(listOf("begin", "call", "end"), order)
        }

    @Test
    fun `the result of the call is handed back untouched`() =
        runTest {
            assertEquals(Outcome.Success(sourceManga("m")), tracked.details("m"))
        }

    @Test
    fun `end runs when the call throws and the exception goes on`() =
        runTest {
            inner.thrown = IllegalStateException("boom")

            assertFailsWith<IllegalStateException> { tracked.chapters("m") }

            assertEquals(listOf("begin", "end"), events)
        }

    @Test
    fun `end runs when the caller is cancelled`() =
        runTest {
            inner.hold = CompletableDeferred()
            val call = async { tracked.chapters("m") }
            runCurrent()
            assertEquals(listOf("begin"), events)

            call.cancel()
            runCurrent()

            assertEquals(listOf("begin", "end"), events)
        }

    @Test
    fun `a failure of the call still ends it`() =
        runTest {
            val failing =
                TrackedSourceClient(
                    object : SourceClient by inner {
                        override suspend fun details(mangaId: String): Outcome<SourceManga> = Outcome.Failure(AppError.Source("no details"))
                    },
                    begin = { events += "begin" },
                    end = { events += "end" },
                )

            assertEquals(Outcome.Failure(AppError.Source("no details")), failing.details("m"))
            assertEquals(listOf("begin", "end"), events)
        }

    @Test
    fun `the id and feeds are the ones of the client behind it`() {
        assertEquals("stub", tracked.sourceId)
        assertEquals(listOf(SourceFeed("recent", "Recent")), tracked.feeds)
        assertEquals(emptyList(), events)
    }
}
