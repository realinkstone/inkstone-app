package moe.boundless.desktop.resilience

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
class ErrorGuardTest {
    private val journal = mutableListOf<String>()
    private val notices = mutableListOf<String>()
    private var left = 0
    private var graphics = 0
    private var now = 1_000_000L

    private fun guard() =
        ErrorGuard(
            record = { journal += it },
            notice = { notices += it },
            leaveScreen = { left++ },
            graphicsFailed = { graphics++ },
            clock = { now },
        )

    private fun boom(): IllegalStateException = IllegalStateException("click handler failed")

    @Test
    fun `an exception is written to the journal with one quiet notice and nothing ends`() {
        val guard = guard()

        val outcome = guard.report("the window", boom())

        assertEquals(GuardOutcome.Reported, outcome)
        assertEquals(1, journal.size)
        assertTrue(journal.single().startsWith("Caught in the window"))
        assertEquals(listOf(ErrorGuard.NOTICE), notices)
        assertEquals(0, left)
    }

    @Test
    fun `the same failure in a quick run is written three times and then only counted`() {
        val guard = guard()
        val error = boom()

        val outcomes = (1..7).map { guard.report("the window", error) }

        assertEquals(List(3) { GuardOutcome.Reported } + List(4) { GuardOutcome.Repeat }, outcomes)
        // Three entries, and one line that says the repeats are no longer written.
        assertEquals(4, journal.size)
        assertEquals(1, notices.size)
    }

    @Test
    fun `a failure that will not stop sends the screen away once and starts counting again`() {
        val guard = guard()
        val error = boom()

        val outcomes = (1..8).map { guard.report("the window", error) }

        assertEquals(GuardOutcome.Tripped, outcomes.last())
        assertEquals(1, left)
        assertTrue(ErrorGuard.TRIPPED_NOTICE in notices)
        // Counting started again, so the next failure is a first one.
        assertEquals(GuardOutcome.Reported, guard.report("the window", error))
        assertEquals(1, left)
    }

    @Test
    fun `the same failure after the window of seconds is a new one`() {
        val guard = guard()
        repeat(5) { guard.report("the window", boom()) }

        now += ErrorGuard.WINDOW_MILLIS + 1

        assertEquals(GuardOutcome.Reported, guard.report("the window", boom()))
    }

    @Test
    fun `different failures do not count against each other`() {
        val guard = guard()
        val first = guard.report("a", IllegalStateException("one"))
        val second = guard.report("a", UnsupportedOperationException("two"))

        assertEquals(GuardOutcome.Reported, first)
        assertEquals(GuardOutcome.Reported, second)
    }

    @Test
    fun `a journal or a notice that throws does not reach the caller`() {
        val guard =
            ErrorGuard(
                record = { error("journal is gone") },
                notice = { error("no window") },
                leaveScreen = { error("no navigator") },
                clock = { now },
            )

        repeat(10) { guard.report("the window", boom()) }
    }

    @Test
    fun `a failure of the drawing layer asks for compatibility mode once`() {
        val guard = guard()
        val render = RuntimeException("wrapped", skikoRenderException())

        assertFalse(ErrorGuard.isGraphicsFailure(boom()))

        guard.report("the window", render)
        now += ErrorGuard.WINDOW_MILLIS + 1
        guard.report("the window", render)

        assertEquals(1, graphics)
    }

    @Test
    fun `the window handler of the factory reports to the guard and does not close the window`() {
        val guard = guard()
        val handler = GuardedWindowErrors(guard).handler()

        handler.onException(boom())

        assertEquals(1, journal.size)
    }

    @Test
    fun `a notice posted before the window exists is shown when the window attaches`() {
        val relay = NoticeRelay()
        relay.post("one")
        relay.post("two")
        val shown = mutableListOf<String>()

        relay.attach { shown += it }
        relay.post("three")
        relay.detach()
        relay.post("four")

        assertEquals(listOf("one", "two", "three"), shown)
    }
}
