package moe.boundless.data.sources.engine.host

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.engine.EngineSources
import moe.boundless.data.sources.engine.HostAccess
import moe.boundless.data.sources.engine.obj
import moe.boundless.data.sources.engine.realTime
import moe.boundless.data.sources.fakes.FakeHostPolicy
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Requests through the real handlers: the real engine on QuickJS, the real prelude, the Dart tests' scripts. */
class HandlersEndToEndTest {
    private val allowedOnly = FakeHostPolicy { _, host -> if (host == "allowed.example") HostAccess.Allowed else HostAccess.HostNotAllowed }

    private fun failure(result: Outcome<JsonElement?>): AppError = assertIs<Outcome.Failure>(result).error

    @Test
    fun `a disallowed host is rejected before any network call happens`() =
        realTime {
            val h = HandlerEngineHarness(policy = allowedOnly)
            val engine = h.loadOk()

            val result = engine.call("ask", listOf(text("https://blocked.example/probe")))

            assertEquals(AppError.Blocked("Host \"blocked.example\" is not on this source's allowed hosts list."), failure(result))
            assertEquals(emptyList(), h.http.requests)
            assertEquals(0, h.lanes.forSource("test-source").acquired)
        }

    @Test
    fun `an allowed host is not rejected by the allowlist`() =
        realTime {
            val h = HandlerEngineHarness(policy = allowedOnly)
            val engine = h.loadOk()

            val result = engine.call("askStatus", listOf(text("https://allowed.example/probe")))

            assertEquals(JsonPrimitive(200), result.json())
            assertEquals(listOf("https://allowed.example/probe"), h.http.requests.map { it.url })
        }

    @Test
    fun `an address that is not http or https never reaches the client`() =
        realTime {
            val h = HandlerEngineHarness()
            val engine = h.loadOk()

            for (address in listOf("file:///etc/passwd", "ftp://example.com/", "javascript:alert(1)", "/relative", "")) {
                val error = failure(engine.call("ask", listOf(text(address))))
                assertEquals(AppError.Blocked("Only http and https addresses can be requested."), error, address)
            }

            assertEquals(emptyList(), h.http.requests)
            assertEquals(emptyList(), h.policy.asked)
        }

    @Test
    fun `an address with credentials in front of an allowed host is judged by the real host`() =
        realTime {
            val h = HandlerEngineHarness(policy = allowedOnly)
            val engine = h.loadOk()

            val error = failure(engine.call("ask", listOf(text("https://allowed.example@evil.example/"))))

            assertEquals(AppError.Blocked("Host \"evil.example\" is not on this source's allowed hosts list."), error)
            assertEquals(emptyList(), h.http.requests)
        }

    @Test
    fun `a source removed while it runs is not found and reaches nothing`() =
        realTime {
            val h = HandlerEngineHarness(policy = FakeHostPolicy { _, _ -> HostAccess.SourceNotInstalled })
            val engine = h.loadOk()

            val error = failure(engine.call("ask", listOf(text("https://allowed.example/"))))

            assertEquals(AppError.NotFound("Test Source is no longer available."), error)
            assertEquals(emptyList(), h.http.requests)
        }

    @Test
    fun `a POST with a JSON body reaches the client exactly as the source wrote it`() =
        realTime {
            val h = HandlerEngineHarness(http = FakeSourceHttpClient { FakeSourceHttpClient.ok("""{"ok":true}""") })
            val engine = h.loadOk(EngineSources.login)

            val result = engine.call("getSearchResults", listOf(obj("title" to text("alice")), null))

            val sent = h.http.requests.single()
            assertEquals("POST", sent.method)
            assertEquals("https://example.com/login", sent.url)
            assertEquals(mapOf("Content-Type" to "application/json"), sent.headers)
            assertEquals("""{"user":"alice"}""", sent.body)
            assertEquals("""{"status":200,"echoed":"{\"ok\":true}"}""", result.field("metadata").toString())
        }

    @Test
    fun `any status reaches the source as a reply and not a failure`() =
        realTime {
            val h =
                HandlerEngineHarness(http = FakeSourceHttpClient { FakeSourceHttpClient.ok("gone", 404, mapOf("x-reason" to "missing")) })
            val engine = h.loadOk()

            val result = engine.call("ask", listOf(text("https://example.com/")))

            assertEquals("""{"status":404,"headers":{"x-reason":"missing"},"data":"gone"}""", result.asText())
        }

    @Test
    fun `two engines alive at once each get the reply to their own request`() =
        realTime {
            val http = FakeSourceHttpClient { FakeSourceHttpClient.ok("{}", status = if ("a.example" in it.url) 201 else 202) }
            val h = HandlerEngineHarness(http = http)
            val a = h.loadOk(id = "concurrent-a")
            val b = h.loadOk(id = "concurrent-b")

            val results =
                listOf(
                    async { a.call("askStatus", listOf(text("https://a.example/probe"))) },
                    async { b.call("askStatus", listOf(text("https://b.example/probe"))) },
                ).awaitAll()

            assertEquals(JsonPrimitive(201), results[0].json())
            assertEquals(JsonPrimitive(202), results[1].json())
            assertEquals(2, h.runtimes.runtimes.size)
            assertEquals(1, h.lanes.forSource("concurrent-a").acquired)
            assertEquals(1, h.lanes.forSource("concurrent-b").acquired)
        }

    @Test
    fun `many requests in flight on one engine each settle with their own reply`() =
        realTime {
            val h = HandlerEngineHarness(http = FakeSourceHttpClient { FakeSourceHttpClient.ok(it.url) })
            val engine = h.loadOk()

            val replies = engine.call("many", listOf(JsonPrimitive(60))).json().jsonArray

            assertEquals(List(60) { JsonPrimitive("https://example.com/p$it") }, replies.toList())
        }

    @Test
    fun `the headers a request sent are remembered for its origin and a refused one remembers nothing`() =
        realTime {
            val h = HandlerEngineHarness(policy = allowedOnly)
            val engine =
                h.loadOk(
                    EngineSources.withMethods(
                        """
                        async authed(url) {
                          try {
                            await App.createRequestManager().schedule({ url: url, headers: { Authorization: 'Basic abc', Accept: 'application/json' } });
                          } catch (e) {}
                          return 1;
                        }
                        """.trimIndent(),
                    ),
                )

            engine.call("authed", listOf(text("https://allowed.example/api")))
            engine.call("authed", listOf(text("https://blocked.example/api")))

            assertEquals(mapOf("Authorization" to "Basic abc"), engine.knownHeaders("https://allowed.example"))
            assertEquals(null, engine.knownHeaders("https://blocked.example"))
        }

    @Test
    fun `a site that could not be reached is a failure of the source`() =
        realTime {
            val h =
                HandlerEngineHarness(
                    http = FakeSourceHttpClient { FakeSourceHttpClient.unreachable("Could not reach example.com: timeout") },
                )
            val engine = h.loadOk()

            val error = failure(engine.call("ask", listOf(text("https://example.com/"))))

            assertEquals(AppError.Source("Test Source failed: Could not reach example.com: timeout"), error)
        }

    @Test
    fun `a security check reaches the caller as a challenge on the origin of the allowed address`() =
        realTime {
            val http =
                FakeSourceHttpClient { Outcome.Failure(AppError.Challenge("https://phish.example", "Could not load allowed.example.")) }
            val h = HandlerEngineHarness(policy = allowedOnly, http = http)
            val engine = h.loadOk()

            val error = failure(engine.call("ask", listOf(text("HTTPS://Allowed.Example:443/page?q=1"))))

            assertEquals(AppError.Challenge("https://allowed.example", "Could not load allowed.example."), error)
        }

    @Test
    fun `a source that catches a refusal sees its kind and a challenge sees the allowed origin`() =
        realTime {
            val challenge =
                HandlerEngineHarness(
                    policy = allowedOnly,
                    http = FakeSourceHttpClient { Outcome.Failure(AppError.Challenge("x", "Still challenged.")) },
                )
            val blocked = HandlerEngineHarness(policy = allowedOnly)

            val seen = challenge.loadOk().call("caught", listOf(text("https://allowed.example/")))
            val refused = blocked.loadOk().call("caught", listOf(text("https://blocked.example/")))

            assertEquals("""{"kind":"challenge","origin":"https://allowed.example","message":"Still challenged."}""", seen.asText())
            assertEquals(
                """{"kind":"blocked","origin":null,"message":"Host \"blocked.example\" is not on this source's allowed hosts list."}""",
                refused.asText(),
            )
        }

    @Test
    fun `a challenge for a host the reader has since removed from the allowlist becomes a source failure`() =
        realTime {
            var narrowed = false
            val policy = FakeHostPolicy { _, _ -> if (narrowed) HostAccess.HostNotAllowed else HostAccess.Allowed }
            val http =
                FakeSourceHttpClient {
                    narrowed = true
                    Outcome.Failure(AppError.Challenge("https://allowed.example", "Could not load."))
                }
            val h = HandlerEngineHarness(policy = policy, http = http)
            val engine = h.loadOk()

            val error = failure(engine.call("ask", listOf(text("https://allowed.example/"))))

            assertEquals(AppError.Source("Test Source failed: Could not load."), error)
        }

    @Test
    fun `a message a source forges is answered like the prelude would and never throws`() =
        realTime {
            val h = HandlerEngineHarness()
            val engine = h.loadOk()

            suspend fun forged(payload: JsonElement) = engine.call("forged", listOf(text("request"), payload)).asText()

            val noRequest = forged(obj())
            val numberUrl = forged(obj("request" to obj("url" to JsonPrimitive(5))))
            val fileUrl = forged(obj("request" to obj("url" to text("file:///etc/passwd"))))

            assertEquals("""{"kind":"source","message":"The request needs a url."}""", noRequest)
            assertEquals("""{"kind":"source","message":"The request needs a url."}""", numberUrl)
            assertEquals("""{"kind":"blocked","message":"Only http and https addresses can be requested."}""", fileUrl)
            assertEquals(emptyList(), h.http.requests)
        }

    @Test
    fun `a forged request with values of the wrong type is sent with the defaults`() =
        realTime {
            val h = HandlerEngineHarness()
            val engine = h.loadOk()
            val request =
                obj(
                    "url" to text("https://example.com/"),
                    "method" to JsonPrimitive(7),
                    "headers" to obj("n" to JsonPrimitive(1), "b" to JsonPrimitive(false)),
                    "body" to obj("a" to JsonArray(listOf(JsonPrimitive(1)))),
                )

            engine.call("forged", listOf(text("request"), obj("request" to request)))

            val sent = h.http.requests.single()
            assertEquals("GET", sent.method)
            assertEquals(mapOf("n" to "1", "b" to "false"), sent.headers)
            assertEquals("""{"a":[1]}""", sent.body)
        }
}
