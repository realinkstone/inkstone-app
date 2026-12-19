package moe.boundless.data.sources.webview.scripts

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.LogLevel
import moe.boundless.core.webview.ScriptResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** One script at a time, in the order the calls were made, and a call that ends early never holds the others back. */
@OptIn(ExperimentalCoroutinesApi::class)
class WebViewScriptRunnerQueueTest {
    @Test
    fun `a second call waits until the first has reported`() =
        runTest {
            val h = RunnerHarness()
            val first = start(h, webScript(script = "one();"))
            val second = start(h, webScript(script = "two();"))

            assertEquals(1, h.hostCalls)
            assertFalse(second.isCompleted)

            h.host.finishScript(0, ScriptResult.Value("1"))
            runCurrent()

            assertEquals(2, h.hostCalls)
            h.host.finishScript(1, ScriptResult.Value("2"))
            runCurrent()
            assertEquals(ScriptResult.Value("1"), first.await())
            assertEquals(ScriptResult.Value("2"), second.await())
        }

    @Test
    fun `calls reach the host in the order they were made`() =
        runTest {
            val h = RunnerHarness()
            val calls = listOf("a();", "b();", "c();").map { start(h, webScript(script = it)) }

            repeat(3) {
                h.host.finishScript(it, ScriptResult.Value("$it"))
                runCurrent()
            }

            assertEquals(listOf("a();", "b();", "c();"), h.host.scripts.map { it.request.script.substringAfterLast("\n") })
            assertEquals(listOf("0", "1", "2"), calls.map { (it.await() as ScriptResult.Value).json })
        }

    @Test
    fun `a failed call does not hold back the next one`() =
        runTest {
            val h = RunnerHarness()
            val first = start(h, webScript(script = "one();"))
            val second = start(h, webScript(script = "two();"))

            h.host.finishScript(0, ScriptResult.Failure("boom"))
            runCurrent()
            h.host.finishScript(1, ScriptResult.Value("2"))
            runCurrent()

            assertEquals(ScriptResult.Failure("boom"), first.await())
            assertEquals(ScriptResult.Value("2"), second.await())
        }

    @Test
    fun `a call cancelled while it waits never reaches the host`() =
        runTest {
            val h = RunnerHarness()
            val first = start(h, webScript(script = "one();"))
            val waiting = start(h, webScript(script = "two();"))
            val third = start(h, webScript(script = "three();"))

            waiting.cancelAndJoin()
            h.host.finishScript(0, ScriptResult.Value("1"))
            runCurrent()

            assertEquals(listOf("one();", "three();"), h.host.scripts.map { it.request.script.substringAfterLast("\n") })
            h.host.finishScript(1, ScriptResult.Value("3"))
            runCurrent()
            assertEquals(ScriptResult.Value("1"), first.await())
            assertEquals(ScriptResult.Value("3"), third.await())
        }

    @Test
    fun `a call cancelled while it runs stops the host and lets the next one run`() =
        runTest {
            val h = RunnerHarness()
            val running = start(h, webScript(script = "one();"))
            val next = start(h, webScript(script = "two();"))

            running.cancelAndJoin()
            runCurrent()

            assertTrue(h.host.scripts[0].cancelled)
            assertEquals(2, h.hostCalls)
            h.host.finishScript(1, ScriptResult.Value("2"))
            runCurrent()
            assertEquals(ScriptResult.Value("2"), next.await())
        }

    @Test
    fun `a host that throws while being stopped is logged and the queue moves on`() =
        runTest {
            val h = RunnerHarness()
            h.spy.cancelFails = IllegalStateException("window gone")
            val running = start(h, webScript(script = "one();"))
            val next = start(h, webScript(script = "two();"))

            running.cancelAndJoin()
            runCurrent()

            assertEquals(2, h.hostCalls)
            assertEquals(
                LogLevel.Warning,
                h.log.entries
                    .single()
                    .level,
            )
            assertTrue(
                "window gone" in
                    h.log.entries
                        .single()
                        .message,
            )
            h.spy.cancelFails = null
            h.host.finishScript(1, ScriptResult.Value("2"))
            runCurrent()
            assertEquals(ScriptResult.Value("2"), next.await())
        }
}
