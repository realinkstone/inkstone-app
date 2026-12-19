package moe.boundless.core.tracing

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

private class RecordingTracer : Tracer {
    val events = mutableListOf<String>()

    override fun begin(name: String): TraceSpan {
        events += "begin $name"
        return TraceSpan { events += "end $name" }
    }
}

class TracerTest {
    @Test
    fun `a span wraps the block and returns its value`() =
        runTest {
            val tracer = RecordingTracer()

            val value =
                tracer.traced("a") {
                    tracer.events += "work"
                    42
                }

            assertEquals(42, value)
            assertEquals(listOf("begin a", "work", "end a"), tracer.events)
        }

    @Test
    fun `a span ends when the block fails`() =
        runTest {
            val tracer = RecordingTracer()

            assertFailsWith<IllegalStateException> { tracer.traced("a") { error("boom") } }

            assertEquals(listOf("begin a", "end a"), tracer.events)
        }

    @Test
    fun `a span ends when the block is cancelled`() =
        runTest {
            val tracer = RecordingTracer()

            assertFailsWith<CancellationException> { tracer.traced("a") { throw CancellationException("stop") } }

            assertEquals(listOf("begin a", "end a"), tracer.events)
        }

    @Test
    fun `spans nest in order`() =
        runTest {
            val tracer = RecordingTracer()

            tracer.traced("outer") { tracer.traced("inner") { } }

            assertEquals(listOf("begin outer", "begin inner", "end inner", "end outer"), tracer.events)
        }

    @Test
    fun `the silent tracer does nothing and can be used twice`() =
        runTest {
            assertEquals(7, NoTracer.traced("a") { 7 })
            assertEquals(8, NoTracer.traced("a") { 8 })
        }

    @Test
    fun `the module binds the silent tracer`() {
        val app = koinApplication { modules(tracingModule) }

        assertSame(NoTracer, app.koin.get<Tracer>())
    }

    @Test
    fun `span names are all distinct`() {
        val names =
            listOf(
                TraceNames.APP_START,
                TraceNames.SOURCE_SEARCH,
                TraceNames.BACKUP_EXPORT,
                TraceNames.BACKUP_PREVIEW,
                TraceNames.BACKUP_RESTORE,
                TraceNames.BACKUP_AUTO,
                TraceNames.BACKUP_IMPORT,
                TraceNames.SOURCE_DETAILS,
                TraceNames.SOURCE_CHAPTERS,
                TraceNames.SOURCE_CHAPTER_DATES,
                TraceNames.SOURCE_SEARCH_TAGS,
                TraceNames.SOURCE_PAGES,
                TraceNames.SOURCE_LOAD,
                TraceNames.SCREEN_SOURCES,
                TraceNames.SCREEN_REPO_CATALOG,
                TraceNames.SCREEN_SOURCE_SETTINGS,
                TraceNames.SCREEN_BROWSE_HOME,
                TraceNames.SCREEN_BROWSE_FIRST_PAGE,
                TraceNames.SCREEN_BROWSE_NEXT_PAGE,
                TraceNames.SCREEN_SERIES,
                TraceNames.SCREEN_SETTINGS,
                TraceNames.SCREEN_LIBRARY,
                TraceNames.SCREEN_LIBRARY_PAGE,
                TraceNames.SCREEN_HISTORY,
                TraceNames.LIBRARY_UPDATE,
                TraceNames.SCREEN_SHELL,
                TraceNames.SCREEN_SEARCH,
                TraceNames.IMAGE_DESCRAMBLE,
            )

        assertEquals(names.size, names.toSet().size)
    }
}
