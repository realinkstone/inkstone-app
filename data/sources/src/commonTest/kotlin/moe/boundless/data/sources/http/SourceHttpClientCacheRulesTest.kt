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
class SourceHttpClientCacheRulesTest {
    private fun counting(body: (String) -> String = { "body" }): Pair<HttpHarness, () -> Int> {
        var calls = 0
        val harness =
            HttpHarness { request ->
                calls++
                FakeHttpTransport.ok(body(request.url))
            }
        return harness to { calls }
    }

    @Test
    fun `the cache key includes the request headers`() =
        runTest {
            val (harness, calls) = counting()

            harness.get("https://example.com/a", mapOf("Authorization" to "Bearer one"))
            harness.get("https://example.com/a", mapOf("Authorization" to "Bearer two"))
            harness.get("https://example.com/a")
            assertEquals(3, calls())

            harness.get("https://example.com/a", mapOf("Authorization" to "Bearer one"))
            assertEquals(3, calls())
        }

    @Test
    fun `header order and name case do not change the cache key`() =
        runTest {
            val (harness, calls) = counting()

            harness.get("https://example.com/a", linkedMapOf("Accept" to "text/html", "X-Token" to "1"))
            harness.get("https://example.com/a", linkedMapOf("x-token" to "1", "accept" to "text/html"))

            assertEquals(1, calls())
        }

    @Test
    fun `two sources that send different headers never share an entry`() =
        runTest {
            val (harness, calls) = counting { "page" }

            harness.get("https://example.com/a", mapOf("Referer" to "https://one.example"))
            harness.get("https://example.com/a", mapOf("Referer" to "https://two.example"))

            assertEquals(2, calls())
        }

    @Test
    fun `header values cannot pass for a separator`() =
        runTest {
            val (harness, calls) = counting()

            harness.get("https://example.com/a", mapOf("a" to "1", "b" to "2"))
            harness.get("https://example.com/a", mapOf("a" to "1b2"))

            assertEquals(2, calls())
        }

    @Test
    fun `concurrent identical GETs are not merged into one request`() =
        runTest {
            val release = CompletableDeferred<Unit>()
            var calls = 0
            val harness =
                HttpHarness {
                    calls++
                    release.await()
                    FakeHttpTransport.ok("body")
                }

            val first = launch { harness.get("https://example.com/a") }
            val second = launch { harness.get("https://example.com/a") }
            runCurrent()
            release.complete(Unit)
            first.join()
            second.join()

            assertEquals(2, calls)
        }

    @Test
    fun `a POST is never cached`() =
        runTest {
            val (harness, calls) = counting()

            harness.post("https://example.com/a")
            harness.post("https://example.com/a")

            assertEquals(2, calls())
        }

    @Test
    fun `a GET with a body is never cached either`() =
        runTest {
            val (harness, calls) = counting()

            harness.client.send(SourceRequest("GET", "https://example.com/a", body = "{\"query\":\"x\"}"))
            harness.client.send(SourceRequest("GET", "https://example.com/a", body = "{\"query\":\"x\"}"))

            assertEquals(2, calls())
        }

    @Test
    fun `a POST does not disturb a cached GET to the same URL`() =
        runTest {
            var gets = 0
            val harness =
                HttpHarness { request ->
                    if (request.method == "GET") gets++
                    FakeHttpTransport.ok("ok")
                }

            harness.get("https://example.com/a")
            harness.post("https://example.com/a")
            harness.get("https://example.com/a")

            assertEquals(1, gets)
        }

    @Test
    fun `a call that keeps nothing stores nothing`() =
        runTest {
            val (harness, calls) = counting()

            harness.get("https://example.com/search?q=a", cache = CachePolicy.NoStore)
            assertEquals(0, harness.client.cache.entryCount())
            harness.get("https://example.com/search?q=a")

            assertEquals(2, calls())
            assertEquals(1, harness.client.cache.entryCount())
        }

    @Test
    fun `a call that keeps nothing still reads an entry that is already there`() =
        runTest {
            val (harness, calls) = counting()
            harness.get("https://example.com/shared")

            harness.get("https://example.com/shared", cache = CachePolicy.NoStore)

            assertEquals(1, calls())
        }
}
