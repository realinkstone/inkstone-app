package moe.boundless.data.sources.webview.challenge

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import moe.boundless.core.common.Cancellable
import moe.boundless.core.common.DefaultDispatcherProvider
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.core.webview.ChallengeCallback
import moe.boundless.core.webview.ChallengeRequest
import moe.boundless.core.webview.ChallengeResult
import moe.boundless.core.webview.NoWebViewHost
import moe.boundless.core.webview.WebViewHost
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.fakes.FakeChallengeSessionStore
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** The coordinator on real threads: callers and the host's answers arrive from anywhere. */
class ChallengeCoordinatorConcurrencyTest {
    /** A host that answers from a thread of its own and counts how many solves overlap. */
    private class ThreadedHost : WebViewHost by NoWebViewHost {
        private val running = AtomicInteger()
        val asked = AtomicInteger()
        val mostAtOnce = AtomicInteger()

        override fun solveChallenge(
            request: ChallengeRequest,
            callback: ChallengeCallback,
        ): Cancellable {
            asked.incrementAndGet()
            val now = running.incrementAndGet()
            mostAtOnce.accumulateAndGet(now) { a, b -> maxOf(a, b) }
            thread {
                running.decrementAndGet()
                callback.onResult(ChallengeResult(true, "<html>${request.url}</html>", "cf_clearance=${request.origin}", "Real/1", null))
            }
            return Cancellable { }
        }
    }

    @Test
    fun `callers from many threads are each answered once with their own page and never overlap on the host`() =
        runBlocking {
            val host = ThreadedHost()
            val registry = WebViewHostRegistry().also { it.host = host }
            val store = FakeChallengeSessionStore { FakeClock().now().toEpochMilliseconds() }
            val coordinator = ChallengeCoordinator(store, registry, DefaultDispatcherProvider, InMemoryErrorLog(), FakeClock())
            val answered = AtomicInteger()

            val urls = (0 until 120).map { "https://site${it % 6}.example/page${it % 9}" }
            val pages =
                urls
                    .map { url ->
                        async(Dispatchers.Default) {
                            val page = CompletableDeferred<ChallengeResult>()
                            coordinator.solve(ChallengeRequest(url, url.substringBeforeLast('/'), "Device/1")) {
                                answered.incrementAndGet()
                                page.complete(it)
                            }
                            page
                        }
                    }.awaitAll()
            val results = withTimeout(30.seconds) { pages.map { it.await() } }

            assertEquals(urls.size, answered.get())
            results.forEachIndexed { index, result ->
                assertTrue(result.solved)
                assertEquals("<html>${urls[index]}</html>", result.html)
            }
            assertEquals(1, host.mostAtOnce.get())
            assertTrue(host.asked.get() <= urls.size)
            assertTrue(coordinator.pendingOrigins.value.isEmpty())
        }
}
