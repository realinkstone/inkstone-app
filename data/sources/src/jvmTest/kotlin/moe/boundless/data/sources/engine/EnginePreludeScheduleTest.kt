package moe.boundless.data.sources.engine

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** `schedule`, `createRequest` and the rate limit message of the prelude on real QuickJS. */
class EnginePreludeScheduleTest {
    private val unreadable = """["rejected",{"message":"The request could not be read.","kind":"source"}]"""
    private val needsUrl = """["rejected",{"message":"The request needs a url.","kind":"source"}]"""

    private suspend fun PreludeHarness.schedule(request: String): JsonObject {
        text("App.createRequestManager().schedule($request)")
        val message = single()
        assertEquals(HostChannels.REQUEST, message.channel)
        return message.payload.getValue("request").jsonObject
    }

    @Test
    fun `a request defaults to GET with no headers and no body`() =
        realTime {
            val h = PreludeHarness.create()

            val request = h.schedule("{ url: 'https://a.example/x' }")

            assertEquals("""{"url":"https://a.example/x","method":"GET","headers":{}}""", request.toString())
        }

    @Test
    fun `the request message carries a call id`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("App.createRequestManager().schedule({ url: 'https://a.example/' })")
            h.text("App.createRequestManager().schedule({ url: 'https://a.example/' })")

            val ids = h.drain().map { it.payload.getValue("id").toString() }

            assertEquals(listOf("1", "2"), ids)
        }

    @Test
    fun `the method is upper cased`() =
        realTime {
            val h = PreludeHarness.create()

            assertEquals(
                "POST",
                h
                    .schedule("{ url: 'https://a.example/', method: 'post' }")
                    .getValue("method")
                    .jsonPrimitive.content,
            )
            assertEquals(
                "GET",
                h
                    .schedule("{ url: 'https://a.example/', method: '' }")
                    .getValue("method")
                    .jsonPrimitive.content,
            )
        }

    @Test
    fun `header values are made strings`() =
        realTime {
            val h = PreludeHarness.create()

            val request = h.schedule("{ url: 'https://a.example/', headers: { A: 1, B: true, C: null, D: 'x' } }")

            assertEquals("""{"A":"1","B":"true","C":"null","D":"x"}""", request.getValue("headers").toString())
        }

    @Test
    fun `headers that are not an object are ignored`() =
        realTime {
            val h = PreludeHarness.create()

            assertEquals("{}", h.schedule("{ url: 'https://a.example/', headers: 'x' }").getValue("headers").toString())
            assertEquals("{}", h.schedule("{ url: 'https://a.example/', headers: ['a'] }").getValue("headers").toString())
        }

    @Test
    fun `a string body is sent as it is and any other value as its JSON text`() =
        realTime {
            val h = PreludeHarness.create()
            val bodies =
                listOf(
                    "'{\"a\":1}'" to """{"a":1}""",
                    "{ a: 1, b: [2] }" to """{"a":1,"b":[2]}""",
                    "5" to "5",
                    "false" to "false",
                    "0" to "0",
                    "''" to "",
                )

            for ((body, expected) in bodies) {
                val request = h.schedule("{ url: 'https://a.example/', method: 'POST', body: $body }")
                assertEquals(expected, request.getValue("body").jsonPrimitive.content, body)
            }
        }

    @Test
    fun `a null undefined or function body sends none`() =
        realTime {
            val h = PreludeHarness.create()

            for (body in listOf("null", "undefined", "function () {}", "Symbol('s')")) {
                val request = h.schedule("{ url: 'https://a.example/', body: $body }")
                assertFalse(request.containsKey("body"), body)
            }
        }

    @Test
    fun `a missing request or a url that is not text rejects and sends nothing`() =
        realTime {
            val h = PreludeHarness.create()

            for (request in listOf("", "null", "undefined", "{}", "{ url: 5 }", "{ url: {} }", "{ url: null }", "'https://a.example/'")) {
                assertEquals(needsUrl, h.settled("App.createRequestManager().schedule($request)").toString(), request)
            }
            h.assertOutboxEmpty()
        }

    @Test
    fun `a request that cannot be stringified rejects without poisoning the outbox`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("var cycle = {}; cycle.me = cycle; 0")

            assertEquals(
                unreadable,
                h.settled("App.createRequestManager().schedule({ url: 'https://a.example/', body: cycle })").toString(),
            )
            assertEquals(unreadable, h.settled("App.createRequestManager().schedule({ url: 'https://a.example/', body: 10n })").toString())
            h.assertOutboxEmpty()
            assertEquals(
                "GET",
                h
                    .schedule("{ url: 'https://a.example/' }")
                    .getValue("method")
                    .jsonPrimitive.content,
            )
        }

    @Test
    fun `schedule never throws even when reading the request does`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("var evil = {}; Object.defineProperty(evil, 'url', { get: function () { throw new Error('no'); } });")

            assertEquals(unreadable, h.settled("App.createRequestManager().schedule(evil)").toString())
            h.assertOutboxEmpty()
        }

    @Test
    fun `createRequest returns its option unchanged`() =
        realTime {
            val h = PreludeHarness.create()

            assertEquals("true", h.text("var o = { url: 'x' }; App.createRequest(o) === o"))
            assertEquals("undefined", h.text("typeof App.createRequest(undefined)"))
        }

    @Test
    fun `a rate limit object is sent at once and nothing waits for it`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("App.createRequestManager({ rateLimit: { requestsPerSecond: 2, requestsPerMinute: 30 } })")

            val message = h.single()

            assertEquals(HostChannels.RATE_LIMIT, message.channel)
            assertEquals("""{"requestsPerSecond":2,"requestsPerMinute":30}""", message.payload.toString())
        }

    @Test
    fun `a rate limit with one field sends that field and a malformed one is still sent for the handler to judge`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("App.createRequestManager({ rateLimit: { requestsPerMinute: 30 } })")
            h.text("App.createRequestManager({ rateLimit: { requestsPerSecond: 'fast' } })")

            val payloads = h.drain().map { it.payload.toString() }

            assertEquals(listOf("""{"requestsPerMinute":30}""", """{"requestsPerSecond":"fast"}"""), payloads)
        }

    @Test
    fun `no options or a rate limit that is not an object sends nothing`() =
        realTime {
            val h = PreludeHarness.create()
            for (options in listOf(
                "",
                "{}",
                "null",
                "{ rateLimit: 5 }",
                "{ rateLimit: null }",
                "{ rateLimit: 'x' }",
                "{ rateLimit: false }",
            )) {
                h.text("App.createRequestManager($options)")
            }

            h.assertOutboxEmpty()
        }
}
