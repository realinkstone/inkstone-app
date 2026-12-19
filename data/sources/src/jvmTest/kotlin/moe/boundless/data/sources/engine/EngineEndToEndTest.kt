package moe.boundless.data.sources.engine

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The engine on real QuickJS with the Dart tests' JavaScript fixtures: settings, requests, state, libraries, two engines. */
class EngineEndToEndTest {
    private val allowedOnly = FakeHostPolicy { _, host -> if (host == "allowed.example") HostAccess.Allowed else HostAccess.HostNotAllowed }

    private suspend fun SourceEngine.search(vararg fields: Pair<String, JsonElement>): Outcome<JsonElement?> =
        call("getSearchResults", listOf(JsonObject(mapOf(*fields)), null))

    private fun Outcome<JsonElement?>.metadata(): JsonElement =
        assertIs<Outcome.Success<JsonElement?>>(this).value!!.jsonObject.getValue("metadata")

    private fun feed(host: String) = "feed" to JsonPrimitive(host)

    // Host allowlist through the request handler

    @Test
    fun `a disallowed host is rejected as blocked before any network call`() =
        realTime {
            val h = RealEngineHarness(policy = allowedOnly)
            val engine = h.loadOk(EngineSources.probe)

            val result = engine.search(feed("blocked.example"))

            assertEquals(
                Outcome.Failure(AppError.Blocked("Host \"blocked.example\" is not on this source's allowed hosts list.")),
                result,
            )
            assertEquals(emptyList(), h.http.requests)
        }

    @Test
    fun `an allowed host goes through to the network`() =
        realTime {
            val h = RealEngineHarness(policy = allowedOnly)
            val engine = h.loadOk(EngineSources.probe)

            val result = engine.search(feed("allowed.example"))

            assertEquals(
                Outcome.Success(
                    JsonObject(
                        mapOf(
                            "results" to kotlinx.serialization.json.JsonArray(emptyList()),
                            "metadata" to JsonNull,
                        ),
                    ),
                ),
                result,
            )
            assertEquals(listOf("https://allowed.example/probe"), h.http.requests.map { it.url })
        }

    // Settings

    @Test
    fun `a setting passed at load reaches the source`() =
        realTime {
            val h = RealEngineHarness()
            val engine = h.loadOk(EngineSources.settings, settings = mapOf("serverUrl" to "https://my-komga.example"))

            assertEquals("""{"serverUrl":"https://my-komga.example"}""", engine.search().metadata().toString())
        }

    @Test
    fun `a setting never set is null`() =
        realTime {
            val h = RealEngineHarness()
            val engine = h.loadOk(EngineSources.settings)

            assertEquals("""{"serverUrl":null}""", engine.search().metadata().toString())
        }

    // The request a source makes

    @Test
    fun `a POST with a JSON body reaches the client exactly as the source wrote it`() =
        realTime {
            val h = RealEngineHarness(http = FakeSourceHttpClient { FakeSourceHttpClient.ok("""{"ok":true}""") })
            val engine = h.loadOk(EngineSources.login)

            val metadata = engine.search("title" to JsonPrimitive("alice")).metadata()

            val sent = h.http.requests.single()
            assertEquals("POST", sent.method)
            assertEquals("https://example.com/login", sent.url)
            assertEquals(mapOf("Content-Type" to "application/json"), sent.headers)
            assertEquals("""{"user":"alice"}""", sent.body)
            assertEquals("""{"status":200,"echoed":"{\"ok\":true}"}""", metadata.toString())
        }

    @Test
    fun `the auth header a request sent is remembered for its origin and the shape headers are not`() =
        realTime {
            val h = RealEngineHarness()
            val engine =
                h.loadOk(
                    EngineSources.withMethods(
                        "async authed() { await App.createRequestManager().schedule({ url: 'https://media.example/api', " +
                            "headers: { Authorization: 'Basic abc', Accept: 'application/json' } }); return 1; }",
                    ),
                )

            engine.call("authed", emptyList())

            assertEquals(mapOf("Authorization" to "Basic abc"), engine.knownHeaders("https://media.example"))
            assertEquals(null, engine.knownHeaders("https://other.example"))
        }

    @Test
    fun `two engines alive at once each get their own reply`() =
        realTime {
            val http = FakeSourceHttpClient { FakeSourceHttpClient.ok("{}", status = if ("a.example" in it.url) 201 else 202) }
            val h = RealEngineHarness(http = http)
            val a = h.loadOk(EngineSources.statusProbe, id = "concurrent-a")
            val b = h.loadOk(EngineSources.statusProbe, id = "concurrent-b")

            val results = listOf(async { a.search(feed("a.example")) }, async { b.search(feed("b.example")) }).awaitAll()

            assertEquals("""{"status":201}""", results[0].metadata().toString())
            assertEquals("""{"status":202}""", results[1].metadata().toString())
            assertEquals(2, h.runtimes.runtimes.size)
        }

    @Test
    fun `two calls on one engine interleave and each settles with its own reply`() =
        realTime {
            val http = FakeSourceHttpClient { FakeSourceHttpClient.ok("{}", status = if ("a.example" in it.url) 201 else 202) }
            val h = RealEngineHarness(http = http)
            val engine = h.loadOk(EngineSources.statusProbe)

            val results = listOf(async { engine.search(feed("a.example")) }, async { engine.search(feed("b.example")) }).awaitAll()

            assertEquals("""{"status":201}""", results[0].metadata().toString())
            assertEquals("""{"status":202}""", results[1].metadata().toString())
        }

    // State

    @Test
    fun `retrieve is undefined for a key never stored`() =
        realTime {
            val h = RealEngineHarness()
            val engine = h.loadOk(EngineSources.state)

            assertEquals("""{"session":null}""", engine.search("action" to JsonPrimitive("retrieve")).metadata().toString())
        }

    @Test
    fun `a value stored on one call is retrievable on a later call`() =
        realTime {
            val h = RealEngineHarness()
            val engine = h.loadOk(EngineSources.state)
            val session = JsonObject(mapOf("token" to JsonPrimitive("abc123"), "expiresAt" to JsonPrimitive(999)))

            engine.search("action" to JsonPrimitive("store"), "value" to session)

            assertEquals(
                """{"session":{"token":"abc123","expiresAt":999}}""",
                engine.search("action" to JsonPrimitive("retrieve")).metadata().toString(),
            )
        }

    @Test
    fun `state persists across a fresh engine load for the same source`() =
        realTime {
            val h = RealEngineHarness()
            val first = h.loadOk(EngineSources.state, id = "state-3")
            first.search("action" to JsonPrimitive("store"), "value" to JsonPrimitive("a-real-session-token"))
            first.close()

            val second = h.loadOk(EngineSources.state, id = "state-3")

            assertEquals(
                """{"session":"a-real-session-token"}""",
                second.search("action" to JsonPrimitive("retrieve")).metadata().toString(),
            )
        }

    @Test
    fun `state of different sources never leaks into each other`() =
        realTime {
            val h = RealEngineHarness()
            val a = h.loadOk(EngineSources.state, id = "state-4a")
            val b = h.loadOk(EngineSources.state, id = "state-4b")

            a.search("action" to JsonPrimitive("store"), "value" to JsonPrimitive("a"))
            b.search("action" to JsonPrimitive("store"), "value" to JsonPrimitive("b"))

            assertEquals("""{"session":"a"}""", a.search("action" to JsonPrimitive("retrieve")).metadata().toString())
            assertEquals("""{"session":"b"}""", b.search("action" to JsonPrimitive("retrieve")).metadata().toString())
        }

    @Test
    fun `a state write the store refuses rejects the script with the store message`() =
        realTime {
            val h = RealEngineHarness()
            h.state.failure = AppError.Storage("Secure storage is locked. Unlock the device and try again.")
            val engine = h.loadOk(EngineSources.state)

            val error = assertIs<Outcome.Failure>(engine.search("action" to JsonPrimitive("store"), "value" to JsonPrimitive("x"))).error

            assertEquals(AppError.Source("Test Source failed: Secure storage is locked. Unlock the device and try again."), error)
        }

    // Libraries and optional methods

    @Test
    fun `crypto-js decrypts a ciphertext made by the real npm package`() =
        realTime {
            val h = RealEngineHarness()
            val engine = h.loadOk(EngineSources.cryptoJs)
            val ciphertext =
                "U2FsdGVkX199mT3VLF8sf3QW7cmaA92M+tBbK972hEP7pBolDYTCIAhN6f6p" +
                    "/iIFb04mrZDHYq8slb1QEYEpv5n1qGjG4Mok3XE1FjLyRKfa8B3GuSu3IqT0" +
                    "nNtXLDr1"

            val metadata =
                engine
                    .search(
                        "ciphertext" to JsonPrimitive(ciphertext),
                        "password" to JsonPrimitive("test-nonce-123"),
                    ).metadata()

            assertEquals(
                "[\"https://cdn.example.com/p1.jpg\",\"https://cdn.example.com/p2.jpg\"]",
                metadata.jsonObject
                    .getValue("plaintext")
                    .jsonPrimitive.content,
            )
            assertEquals(
                "5d41402abc4b2a76b9719d911017c592",
                metadata.jsonObject
                    .getValue("md5")
                    .jsonPrimitive.content,
            )
        }

    @Test
    fun `an optional method is reported only when the source has it`() =
        realTime {
            val h = RealEngineHarness()
            val without = h.loadOk(EngineSources.withMethods(""), id = "dates-none")
            val with =
                h.loadOk(
                    EngineSources.withMethods("async getChapterDates(id) { return { dates: { 'chapter-1': 5 }, remaining: 0 }; }"),
                    id = "dates-some",
                )

            assertFalse(without.hasMethod("getChapterDates"))
            assertTrue(with.hasMethod("getChapterDates"))
            assertEquals(
                """{"dates":{"chapter-1":5},"remaining":0}""",
                with
                    .call(
                        "getChapterDates",
                        listOf(JsonPrimitive("x")),
                    ).let { assertIs<Outcome.Success<JsonElement?>>(it).value.toString() },
            )
        }

    @Test
    fun `text with quotes line breaks and emoji survives the trip in and out`() =
        realTime {
            val h = RealEngineHarness()
            val engine = h.loadOk(EngineSources.withMethods("async echo(text) { return { text: text, length: text.length }; }"))
            val text = unusualText()

            val result = assertIs<Outcome.Success<JsonElement?>>(engine.call("echo", listOf(JsonPrimitive(text)))).value

            assertEquals(
                text,
                result!!
                    .jsonObject
                    .getValue("text")
                    .jsonPrimitive.content,
            )
        }

    @Test
    fun `a large result comes back whole`() =
        realTime {
            val h = RealEngineHarness()
            val engine = h.loadOk(EngineSources.withMethods("async big() { return 'x'.repeat(2000000); }"))

            val result = assertIs<Outcome.Success<JsonElement?>>(engine.call("big", emptyList())).value

            assertEquals(2_000_000, result!!.jsonPrimitive.content.length)
        }
}
