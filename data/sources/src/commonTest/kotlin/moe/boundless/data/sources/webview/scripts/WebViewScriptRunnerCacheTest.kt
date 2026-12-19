package moe.boundless.data.sources.webview.scripts

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.webview.ScriptResult
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.webview.WebScriptRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val answer = ScriptResult.Value("""{"token":"abc"}""")

/** The 45 second cache of successes, its key, and the failures it must never keep. */
@OptIn(ExperimentalCoroutinesApi::class)
class WebViewScriptRunnerCacheTest {
    @Test
    fun `an identical call is answered from the cache without the host`() =
        runTest {
            val h = RunnerHarness()
            runAnswered(h, webScript(), answer)

            val again = runAnswered(h, webScript(), ScriptResult.Value("unused"))

            assertEquals(answer, again)
            assertEquals(1, h.hostCalls)
        }

    @Test
    fun `the same script from another source is not served from the cache`() =
        runTest {
            val h = RunnerHarness()
            runAnswered(h, webScript(sourceId = "a"), answer)

            val other = runAnswered(h, webScript(sourceId = "b"), ScriptResult.Value("""{"token":"other"}"""))

            assertEquals(ScriptResult.Value("""{"token":"other"}"""), other)
            assertEquals(2, h.hostCalls)
        }

    @Test
    fun `the host is told the allowed hosts and the script starts with a guard`() =
        runTest {
            val h = RunnerHarness()

            runAnswered(h, webScript(script = "run();", allowedHosts = listOf("Good.example")), answer)

            val sent = h.host.scripts.single()
            assertEquals(listOf("Good.example"), sent.request.allowedHosts)
            assertTrue(sent.request.script.startsWith("if(location.hostname"))
            assertTrue(sent.request.script.contains("\"good.example\""))
        }

    @Test
    fun `an entry still answers when it is exactly as old as its life`() =
        runTest {
            val h = RunnerHarness()
            runAnswered(h, webScript(), answer)
            h.clock.advance(SourceLimits.webViewScriptCacheTtl)

            runAnswered(h, webScript(), ScriptResult.Value("unused"))

            assertEquals(1, h.hostCalls)
        }

    @Test
    fun `an entry older than its life is asked for again`() =
        runTest {
            val h = RunnerHarness()
            runAnswered(h, webScript(), answer)
            h.clock.advance(SourceLimits.webViewScriptCacheTtl + 1.milliseconds)

            val fresh = runAnswered(h, webScript(), ScriptResult.Value("fresh"))

            assertEquals(ScriptResult.Value("fresh"), fresh)
            assertEquals(2, h.hostCalls)
        }

    @Test
    fun `the life of an entry is 45 seconds`() {
        assertEquals(45.seconds, SourceLimits.webViewScriptCacheTtl)
    }

    @Test
    fun `every input that changes the page is part of the key`() =
        runTest {
            val h = RunnerHarness()
            val base = webScript(script = "s();", html = "<p>1</p>", url = "https://example.com/a", baseUrl = "https://example.com")
            runAnswered(h, base, answer)
            val variants: List<WebScriptRequest> =
                listOf(
                    base.copy(html = "<p>2</p>"),
                    base.copy(html = null),
                    base.copy(url = "https://example.com/b"),
                    base.copy(url = null),
                    base.copy(baseUrl = "https://other.example"),
                    base.copy(script = "t();"),
                    base.copy(runBeforePageScripts = true),
                )

            variants.forEachIndexed { index, variant ->
                val before = h.hostCalls
                runAnswered(h, variant, ScriptResult.Value("$index"))
                assertEquals(before + 1, h.hostCalls, "variant $index was served from the cache")
            }
        }

    @Test
    fun `the timeout is not part of the key`() =
        runTest {
            val h = RunnerHarness()
            runAnswered(h, webScript(timeoutMillis = 5_000), answer)

            val again = runAnswered(h, webScript(timeoutMillis = 90_000), ScriptResult.Value("unused"))

            assertEquals(answer, again)
            assertEquals(1, h.hostCalls)
        }

    @Test
    fun `a script error is not kept`() =
        runTest {
            val h = RunnerHarness()
            runAnswered(h, webScript(), ScriptResult.Failure("boom"))

            val again = runAnswered(h, webScript(), answer)

            assertEquals(answer, again)
            assertEquals(2, h.hostCalls)
        }

    @Test
    fun `a timeout is not kept`() =
        runTest {
            val h = RunnerHarness()
            val first = start(h, webScript(timeoutMillis = 1_000))
            advanceTimeBy(1.seconds)
            runCurrent()
            assertEquals(ScriptResult.Failure("timed out after 1000ms"), first.await())

            val again = runAnswered(h, webScript(timeoutMillis = 1_000), answer)

            assertEquals(answer, again)
            assertEquals(2, h.hostCalls)
        }

    @Test
    fun `a failure after an expired success stores nothing`() =
        runTest {
            val h = RunnerHarness()
            runAnswered(h, webScript(script = "s();"), answer)
            h.clock.advance(SourceLimits.webViewScriptCacheTtl + 1.milliseconds)
            runAnswered(h, webScript(script = "s();"), ScriptResult.Failure("boom"))

            // The old entry had expired and the failure stored nothing, so the next call asks the host again.
            runAnswered(h, webScript(script = "s();"), answer)

            assertEquals(3, h.hostCalls)
        }

    @Test
    fun `a script that reported nothing is a success and is kept`() =
        runTest {
            val h = RunnerHarness()
            runAnswered(h, webScript(), ScriptResult.Value(null))

            val again = runAnswered(h, webScript(), ScriptResult.Value("unused"))

            assertEquals(ScriptResult.Value(null), again)
            assertEquals(1, h.hostCalls)
        }

    @Test
    fun `a cache hit does not wait for a call that is running`() =
        runTest {
            val h = RunnerHarness()
            runAnswered(h, webScript(script = "kept();"), answer)
            val running = start(h, webScript(script = "slow();"))

            val hit = start(h, webScript(script = "kept();"))

            assertTrue(hit.isCompleted)
            assertEquals(answer, hit.await())
            assertFalse(running.isCompleted)
            h.host.finishScript(1, ScriptResult.Value("1"))
            runCurrent()
            running.await()
        }

    @Test
    fun `two identical calls made together both run`() =
        runTest {
            val h = RunnerHarness()
            val first = start(h, webScript())
            val second = start(h, webScript())

            h.host.finishScript(0, answer)
            runCurrent()

            assertEquals(2, h.hostCalls)
            h.host.finishScript(1, answer)
            runCurrent()
            assertEquals(answer, first.await())
            assertEquals(answer, second.await())
        }

    @Test
    fun `a success is kept from the moment the run finished`() =
        runTest {
            val h = RunnerHarness()
            val call = start(h, webScript())
            h.clock.advance(40.seconds)
            h.host.finishScript(0, answer)
            runCurrent()
            call.await()

            // Forty seconds into the run, but only 10 seconds old, so it still answers 45 seconds after the run started.
            h.clock.advance(10.seconds)
            runAnswered(h, webScript(), ScriptResult.Value("unused"))

            assertEquals(1, h.hostCalls)
        }
}
