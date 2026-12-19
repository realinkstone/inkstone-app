package moe.boundless.data.sources.webview.scripts

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.LogLevel
import moe.boundless.core.webview.NoWebViewHost
import moe.boundless.core.webview.ScriptResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** What the host is asked to run, what comes back, and how a host that misbehaves is handled. */
@OptIn(ExperimentalCoroutinesApi::class)
class WebViewScriptRunnerTest {
    @Test
    fun `the host gets the shim in front of the script`() =
        runTest {
            val h = RunnerHarness()
            val call = start(h, webScript(script = "go();"))

            assertEquals(
                WebViewShim.SOURCE + "\ngo();",
                h.host.scripts
                    .single()
                    .request.script,
            )
            h.host.finishScript(0, ScriptResult.Value("1"))
            runCurrent()
            call.await()
        }

    @Test
    fun `an html run hands the markup and its base address to the host`() =
        runTest {
            val h = RunnerHarness()
            val call = start(h, webScript(html = "<p>hi</p>", url = null, baseUrl = "https://example.com/base"))

            val sent =
                h.host.scripts
                    .single()
                    .request
            assertEquals("<p>hi</p>", sent.html)
            assertNull(sent.url)
            assertEquals("https://example.com/base", sent.baseUrl)
            h.host.finishScript(0, ScriptResult.Value("1"))
            runCurrent()
            call.await()
        }

    @Test
    fun `a url run hands the address to the host`() =
        runTest {
            val h = RunnerHarness()
            val call = start(h, webScript(html = null, url = "https://example.com/reader"))

            val sent =
                h.host.scripts
                    .single()
                    .request
            assertNull(sent.html)
            assertEquals("https://example.com/reader", sent.url)
            h.host.finishScript(0, ScriptResult.Value("1"))
            runCurrent()
            call.await()
        }

    @Test
    fun `the document start flag reaches the host`() =
        runTest {
            val h = RunnerHarness()
            val early = start(h, webScript(runBeforePageScripts = true))
            h.host.finishScript(0, ScriptResult.Value("1"))
            runCurrent()
            early.await()
            val late = start(h, webScript(script = "other();", runBeforePageScripts = false))

            assertEquals(listOf(true, false), h.host.scripts.map { it.request.runBeforePageScripts })
            h.host.finishScript(1, ScriptResult.Value("1"))
            runCurrent()
            late.await()
        }

    @Test
    fun `the run is made under the user agent of the host`() =
        runTest {
            val h = RunnerHarness()
            val call = start(h)

            assertEquals(
                h.host.userAgent,
                h.host.scripts
                    .single()
                    .request.userAgent,
            )
            h.host.finishScript(0, ScriptResult.Value("1"))
            runCurrent()
            call.await()
        }

    @Test
    fun `the host is given the challenge solver to clear a check with`() =
        runTest {
            val h = RunnerHarness()
            val call = start(h)

            assertSame(h.solver, h.spy.solvers.single())
            h.host.finishScript(0, ScriptResult.Value("1"))
            runCurrent()
            call.await()
        }

    @Test
    fun `a reported value comes back as it was reported`() =
        runTest {
            val h = RunnerHarness()

            val result = runAnswered(h, webScript(), ScriptResult.Value("""{"pages":["a","b"]}"""))

            assertEquals(ScriptResult.Value("""{"pages":["a","b"]}"""), result)
        }

    @Test
    fun `a script that reported nothing comes back as a null value`() =
        runTest {
            val h = RunnerHarness()

            val result = runAnswered(h, webScript(), ScriptResult.Value(null))

            assertEquals(ScriptResult.Value(null), result)
        }

    @Test
    fun `a script error comes back as a failure with its message`() =
        runTest {
            val h = RunnerHarness()

            val result = runAnswered(h, webScript(), ScriptResult.Failure("boom"))

            assertEquals(ScriptResult.Failure("boom"), result)
        }

    @Test
    fun `a host that answers twice is heard once`() =
        runTest {
            val h = RunnerHarness()
            val call = start(h)

            h.host.finishScript(0, ScriptResult.Value("1"))
            h.host.finishScript(0, ScriptResult.Failure("late"))
            runCurrent()

            assertEquals(ScriptResult.Value("1"), call.await())
        }

    @Test
    fun `a host that throws when asked to run gives a failure and is logged`() =
        runTest {
            val h = RunnerHarness()
            h.spy.runFails = IllegalStateException("no window")

            val result = runAnswered(h, webScript(), ScriptResult.Value("1"))

            assertEquals(ScriptResult.Failure("The web view could not run the script."), result)
            assertEquals(
                LogLevel.Error,
                h.log.entries
                    .single()
                    .level,
            )
            assertTrue(
                "no window" in
                    h.log.entries
                        .single()
                        .message,
            )
        }

    @Test
    fun `a host that threw does not hold back the next call`() =
        runTest {
            val h = RunnerHarness()
            h.spy.runFails = IllegalStateException("no window")
            runAnswered(h, webScript(script = "one();"), ScriptResult.Value("1"))
            h.spy.runFails = null

            val result = runAnswered(h, webScript(script = "two();"), ScriptResult.Value("2"))

            assertEquals(ScriptResult.Value("2"), result)
        }

    @Test
    fun `with no web view installed the answer is the failure the placeholder host gives`() =
        runTest {
            val h = RunnerHarness()
            h.registry.host = NoWebViewHost

            val result = h.runner.run(webScript())

            assertEquals(ScriptResult.Failure("No web view is available."), result)
        }

    @Test
    fun `a host installed after the runner was built is the one that runs`() =
        runTest {
            val h = RunnerHarness()
            val replacement = SpyWebViewHost()
            h.registry.host = replacement
            val call = start(h)

            assertEquals(1, replacement.inner.scripts.size)
            assertTrue(h.host.scripts.isEmpty())
            replacement.inner.finishScript(0, ScriptResult.Value("1"))
            runCurrent()
            call.await()
        }

    @Test
    fun `a call is not answered before the host reports`() =
        runTest {
            val h = RunnerHarness()
            val call = start(h)

            assertFalse(call.isCompleted)
            h.host.finishScript(0, ScriptResult.Value("1"))
            runCurrent()
            assertTrue(call.isCompleted)
        }
}
