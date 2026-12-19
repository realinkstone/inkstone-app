package moe.boundless.data.sources.http

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.testing.FakeHttpTransport
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class SourceHttpClientGateTest {
    private val started = mutableListOf<String>()
    private val releases = mutableMapOf<String, CompletableDeferred<Unit>>()

    private fun harness() =
        HttpHarness { request ->
            started += request.url
            releases.getOrPut(request.url) { CompletableDeferred() }.await()
            FakeHttpTransport.ok("ok")
        }

    private fun release(url: String) = releases.getOrPut(url) { CompletableDeferred() }.complete(Unit)

    @Test
    fun `only six requests to one origin run at once`() =
        runTest {
            val harness = harness()
            for (i in 0 until 9) backgroundScope.launch { harness.get("https://example.com/p/$i") }
            runCurrent()

            assertEquals(6, started.size)
        }

    @Test
    fun `a finished request lets the next waiter in order`() =
        runTest {
            val harness = harness()
            for (i in 0 until 9) backgroundScope.launch { harness.get("https://example.com/p/$i") }
            runCurrent()

            release("https://example.com/p/3")
            runCurrent()
            assertEquals("https://example.com/p/6", started.last())
            assertEquals(7, started.size)

            release("https://example.com/p/0")
            runCurrent()
            assertEquals("https://example.com/p/7", started.last())
        }

    @Test
    fun `another origin is not held back by a full one`() =
        runTest {
            val harness = harness()
            for (i in 0 until 6) backgroundScope.launch { harness.get("https://example.com/p/$i") }
            backgroundScope.launch { harness.get("https://other.example/p") }
            runCurrent()

            assertEquals(7, started.size)
            assertEquals("https://other.example/p", started.last())
        }

    @Test
    fun `a waiter that is cancelled gives up its place`() =
        runTest {
            val harness = harness()
            for (i in 0 until 6) backgroundScope.launch { harness.get("https://example.com/p/$i") }
            val leaving = backgroundScope.launch { harness.get("https://example.com/p/6") }
            backgroundScope.launch { harness.get("https://example.com/p/7") }
            runCurrent()

            leaving.cancel()
            runCurrent()
            release("https://example.com/p/0")
            runCurrent()

            assertEquals("https://example.com/p/7", started.last())
            assertEquals(7, started.size)
        }

    @Test
    fun `a failed request frees its slot`() =
        runTest {
            val harness = HttpHarness { FakeHttpTransport.unreachable("down") }

            repeat(20) { harness.get("https://example.com/p/$it") }

            assertEquals(20, harness.transport.requests.size)
        }

    @Test
    fun `a request served from the cache does not use a slot`() =
        runTest {
            val harness = harness()
            release("https://example.com/cached")
            harness.get("https://example.com/cached")
            for (i in 0 until 6) backgroundScope.launch { harness.get("https://example.com/p/$i") }
            runCurrent()

            harness.get("https://example.com/cached")

            assertEquals(7, started.size)
        }
}
