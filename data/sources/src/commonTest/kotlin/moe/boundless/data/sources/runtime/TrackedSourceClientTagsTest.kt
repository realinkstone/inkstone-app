package moe.boundless.data.sources.runtime

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SearchTag
import moe.boundless.data.sources.runtime.tracing.ScriptedSourceClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** The tag call is announced to the runtime like every other, so an engine is never closed under it. */
@OptIn(ExperimentalCoroutinesApi::class)
class TrackedSourceClientTagsTest {
    private val events = mutableListOf<String>()
    private val inner = ScriptedSourceClient(events)
    private val tracked =
        TrackedSourceClient(
            inner,
            begin = { events += "begin" },
            end = { events += "end" },
        )

    @Test
    fun `the tag call is bracketed by begin and end`() =
        runTest {
            tracked.searchTags()

            assertEquals(listOf("begin", "work searchTags", "end"), events)
            assertEquals(listOf("searchTags"), inner.calls)
        }

    @Test
    fun `the tags of the client behind it are handed back untouched`() =
        runTest {
            assertEquals(Outcome.Success(listOf(SearchTag("action", "Action"))), tracked.searchTags())
        }

    @Test
    fun `a failed tag call is handed back and still ends`() =
        runTest {
            inner.tagsResult = Outcome.Failure(AppError.Source("filter down"))

            assertEquals(Outcome.Failure(AppError.Source("filter down")), tracked.searchTags())
            assertEquals(listOf("begin", "work searchTags", "end"), events)
        }

    @Test
    fun `end runs when the tag call throws and the exception goes on`() =
        runTest {
            inner.onCall = { throw IllegalStateException("boom") }

            assertFailsWith<IllegalStateException> { tracked.searchTags() }

            assertEquals(listOf("begin", "end"), events)
        }

    @Test
    fun `end runs when the caller of the tag call is cancelled`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            inner.onCall = { gate.await() }
            val call = async { tracked.searchTags() }
            runCurrent()
            assertEquals(listOf("begin"), events)

            call.cancel()
            runCurrent()

            assertEquals(listOf("begin", "end"), events)
        }
}
