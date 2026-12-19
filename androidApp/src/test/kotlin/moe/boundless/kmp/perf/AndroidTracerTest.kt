package moe.boundless.kmp.perf

import moe.boundless.core.tracing.TraceNames
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The tracer over a recording sink, so what it asks the system to write is visible without a device. */
class AndroidTracerTest {
    private val sink = RecordingSectionSink()
    private var on = true
    private val cookies = CookieSource(start = 7)
    private val tracer = AndroidTracer(sink, cookies, TracingSwitch { on })

    @Test
    fun `a span begins a section under the name it was given`() {
        tracer.begin(TraceNames.SOURCE_SEARCH)

        assertEquals(listOf(RecordingSectionSink.Call("begin", "source.search", 7)), sink.calls)
    }

    @Test
    fun `ending a span ends the section it began with the same name and cookie`() {
        val span = tracer.begin(TraceNames.SOURCE_DETAILS)

        span.end()

        assertEquals(
            listOf(
                RecordingSectionSink.Call("begin", "source.details", 7),
                RecordingSectionSink.Call("end", "source.details", 7),
            ),
            sink.calls,
        )
    }

    @Test
    fun `a span ends once even when ended twice`() {
        val span = tracer.begin("a")

        span.end()
        span.end()

        assertEquals(1, sink.ends.size)
    }

    @Test
    fun `a span ends the same section when ended on another thread`() {
        val span = tracer.begin("a")

        val worker = Thread { span.end() }
        worker.start()
        worker.join()

        assertEquals(sink.begins.single().copy(kind = "end"), sink.ends.single())
    }

    @Test
    fun `two open spans of one name have different cookies`() {
        val first = tracer.begin("source.search")
        val second = tracer.begin("source.search")

        second.end()
        first.end()

        val cookiesBegun = sink.begins.map { it.cookie }
        assertEquals(2, cookiesBegun.toSet().size)
        assertEquals(listOf(cookiesBegun[1], cookiesBegun[0]), sink.ends.map { it.cookie })
    }

    @Test
    fun `a name over the limit is cut for the begin and for the end`() {
        val span = tracer.begin("n".repeat(200))

        span.end()

        assertEquals("n".repeat(127), sink.begins.single().name)
        assertEquals("n".repeat(127), sink.ends.single().name)
    }

    @Test
    fun `with tracing off begin touches neither the sink nor the cookie source`() {
        on = false

        val span = tracer.begin("a")
        span.end()
        tracer.begin("b").end()

        assertTrue(sink.calls.isEmpty(), "the sink was called: ${sink.calls}")
        assertEquals(7, cookies.next(), "a cookie was taken while tracing was off")
    }

    @Test
    fun `with tracing off every span is the same shared no op`() {
        on = false

        assertSame(tracer.begin("a"), tracer.begin("b"))
    }

    @Test
    fun `the no op span is shared across tracers`() {
        on = false
        val other = AndroidTracer(RecordingSectionSink(), CookieSource(), TracingSwitch { false })

        assertSame(tracer.begin("a"), other.begin("a"))
    }

    @Test
    fun `a span begun while tracing was on still ends after it goes off`() {
        val span = tracer.begin("a")
        on = false

        span.end()

        assertEquals(1, sink.ends.size)
    }

    @Test
    fun `a span begun while tracing was off writes nothing when it goes on`() {
        on = false
        val span = tracer.begin("a")
        on = true

        span.end()

        assertTrue(sink.calls.isEmpty())
    }

    @Test
    fun `a trace started later picks up the spans after it`() {
        on = false
        tracer.begin("early").end()
        on = true
        tracer.begin("late").end()

        assertEquals(listOf("late"), sink.begins.map { it.name })
    }

    @Test
    fun `the cookie of each span is a fresh one`() {
        tracer.begin("a")
        tracer.begin("b")

        val cookies = sink.begins.map { it.cookie }
        assertNotEquals(cookies[0], cookies[1])
    }
}
