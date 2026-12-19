package moe.boundless.data.sources.webview.scripts

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.webview.ScriptResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** The request's own timeout, counted from when its run starts, and what a timeout leaves behind. */
@OptIn(ExperimentalCoroutinesApi::class)
class WebViewScriptRunnerTimeoutTest {
    @Test
    fun `a run that does not report in time fails with the time it was given`() =
        runTest {
            val h = RunnerHarness()
            val call = start(h, webScript(timeoutMillis = 5_000))

            advanceTimeBy(5_000.milliseconds - 1.milliseconds)
            runCurrent()
            assertFalse(call.isCompleted)

            advanceTimeBy(1.milliseconds)
            runCurrent()
            assertEquals(ScriptResult.Failure("timed out after 5000ms"), call.await())
        }

    @Test
    fun `a timeout cancels the host`() =
        runTest {
            val h = RunnerHarness()
            val call = start(h, webScript(timeoutMillis = 5_000))

            advanceTimeBy(5.seconds)
            runCurrent()

            assertTrue(
                h.host.scripts
                    .single()
                    .cancelled,
            )
            call.await()
        }

    @Test
    fun `a run that reports in time is not cancelled`() =
        runTest {
            val h = RunnerHarness()
            val call = start(h, webScript(timeoutMillis = 5_000))

            advanceTimeBy(4.seconds)
            h.host.finishScript(0, ScriptResult.Value("1"))
            runCurrent()
            advanceTimeBy(10.seconds)
            runCurrent()

            assertFalse(
                h.host.scripts
                    .single()
                    .cancelled,
            )
            assertEquals(ScriptResult.Value("1"), call.await())
        }

    @Test
    fun `the limit is the one the request asked for and not a fixed one`() =
        runTest {
            val h = RunnerHarness()
            val call = start(h, webScript(timeoutMillis = 100_000))

            advanceTimeBy(99.seconds)
            runCurrent()
            assertFalse(call.isCompleted)

            h.host.finishScript(0, ScriptResult.Value("1"))
            runCurrent()
            call.await()
        }

    @Test
    fun `the timeout counts from when the run starts and not from when the call waited`() =
        runTest {
            val h = RunnerHarness()
            val first = start(h, webScript(script = "one();", timeoutMillis = 10_000))
            val second = start(h, webScript(script = "two();", timeoutMillis = 10_000))
            advanceTimeBy(8.seconds)
            h.host.finishScript(0, ScriptResult.Value("1"))
            runCurrent()
            first.await()

            // Eighteen seconds after the second call was made, but just under ten after its run began.
            advanceTimeBy(9_999.milliseconds)
            runCurrent()
            assertFalse(second.isCompleted)

            advanceTimeBy(1.milliseconds)
            runCurrent()
            assertEquals(ScriptResult.Failure("timed out after 10000ms"), second.await())
        }

    @Test
    fun `a timed out run does not hold back the next call`() =
        runTest {
            val h = RunnerHarness()
            val first = start(h, webScript(script = "one();", timeoutMillis = 1_000))
            val second = start(h, webScript(script = "two();"))

            advanceTimeBy(1.seconds)
            runCurrent()

            assertEquals(ScriptResult.Failure("timed out after 1000ms"), first.await())
            assertEquals(2, h.hostCalls)
            h.host.finishScript(1, ScriptResult.Value("2"))
            runCurrent()
            assertEquals(ScriptResult.Value("2"), second.await())
        }

    @Test
    fun `an answer that arrives after the timeout changes nothing`() =
        runTest {
            val h = RunnerHarness()
            val call = start(h, webScript(timeoutMillis = 1_000))
            advanceTimeBy(1.seconds)
            runCurrent()

            h.host.finishScript(0, ScriptResult.Value("late"))
            runCurrent()

            assertEquals(ScriptResult.Failure("timed out after 1000ms"), call.await())
        }

    @Test
    fun `a late answer after a timeout is not kept for the next identical call`() =
        runTest {
            val h = RunnerHarness()
            val first = start(h, webScript(timeoutMillis = 1_000))
            advanceTimeBy(1.seconds)
            runCurrent()
            h.host.finishScript(0, ScriptResult.Value("late"))
            runCurrent()
            first.await()

            val second = start(h, webScript(timeoutMillis = 1_000))

            assertEquals(2, h.hostCalls)
            h.host.finishScript(1, ScriptResult.Value("fresh"))
            runCurrent()
            assertEquals(ScriptResult.Value("fresh"), second.await())
        }
}
