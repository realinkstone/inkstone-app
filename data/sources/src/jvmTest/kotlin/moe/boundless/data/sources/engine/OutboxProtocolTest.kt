package moe.boundless.data.sources.engine

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.boundless.core.common.Outcome
import moe.boundless.core.js.JsRuntime
import moe.boundless.core.testing.quickJsRuntimeFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * The host protocol of the design document, run for real: a source class awaits a request, the test plays the engine
 * (reads the outbox, answers with `__settle`), and the call settles through the outbox. It started as a miniature of the
 * prelude and now runs the real [EnginePrelude], so the protocol stays an executable specification.
 */
class OutboxProtocolTest {
    private suspend fun newRuntime(): JsRuntime {
        val runtime = assertIs<Outcome.Success<JsRuntime>>(quickJsRuntimeFactory().create()).value
        runtime.text(EnginePrelude.bridge(emptyMap()))
        runtime.text(SOURCE)
        return runtime
    }

    private suspend fun JsRuntime.text(script: String): String? = assertIs<Outcome.Success<String?>>(evaluate(script)).value

    /** What the engine does after every step: read the outbox, and decode each message. */
    private suspend fun JsRuntime.drain(): List<HostMessage> {
        val array: JsonArray = Json.parseToJsonElement(checkNotNull(text("__drain()"))).jsonArray
        return array.map {
            val message = it.jsonObject
            HostMessage(message.getValue("c").jsonPrimitive.content, message.getValue("p").jsonObject)
        }
    }

    @Test
    fun `a call that awaits a request leaves the request and settles after the reply`() =
        runTest {
            val runtime = newRuntime()

            runtime.text("__invoke(1, 'getSearchResults', { feed: 'recent' })")
            val asked = runtime.drain().single()

            assertEquals(HostChannels.REQUEST, asked.channel)
            assertEquals(
                "https://example.com/recent",
                asked.payload
                    .getValue("request")
                    .jsonObject
                    .getValue("url")
                    .jsonPrimitive.content,
            )

            runtime.text("__settle(${asked.payload.getValue("id")}, true, { status: 200 })")
            val settled = runtime.drain().single()

            assertEquals(HostChannels.SETTLE, settled.channel)
            assertEquals(
                "true",
                settled.payload
                    .getValue("ok")
                    .jsonPrimitive.content,
            )
            assertEquals(
                """{"results":[200],"metadata":null}""",
                settled.payload
                    .getValue("json")
                    .jsonPrimitive.content,
            )
        }

    @Test
    fun `a source that throws settles with its message and stack`() =
        runTest {
            val runtime = newRuntime()

            runtime.text("__invoke(2, 'explode')")
            val settled = runtime.drain().single().payload

            assertEquals("false", settled.getValue("ok").jsonPrimitive.content)
            assertEquals("exploded", settled.getValue("message").jsonPrimitive.content)
            assertEquals(true, settled.containsKey("stack"))
        }

    @Test
    fun `a rejected host reply reaches the source as a plain object with a message`() =
        runTest {
            val runtime = newRuntime()
            runtime.text("__invoke(3, 'getSearchResults', { feed: 'recent' })")
            val id =
                runtime
                    .drain()
                    .single()
                    .payload
                    .getValue("id")

            runtime.text("__settle($id, false, { message: 'Could not reach example.com' })")
            val settled: JsonObject = runtime.drain().single().payload

            assertEquals("false", settled.getValue("ok").jsonPrimitive.content)
            assertEquals("Could not reach example.com", settled.getValue("message").jsonPrimitive.content)
        }

    private suspend fun JsRuntime.askedId(): JsonElement = drain().single().payload.getValue("id")

    @Test
    fun `a rejection keeps its kind and origin in the settle message`() =
        runTest {
            val runtime = newRuntime()
            runtime.text("__invoke(6, 'lax', { feed: 'recent' })")
            val id = runtime.askedId()

            runtime.text("__settle($id, false, { message: 'Blocked', kind: 'challenge', origin: 'https://example.com' })")
            val settled = runtime.drain().single().payload

            assertEquals("false", settled.getValue("ok").jsonPrimitive.content)
            assertEquals("Blocked", settled.getValue("message").jsonPrimitive.content)
            assertEquals("challenge", settled.getValue("kind").jsonPrimitive.content)
            assertEquals("https://example.com", settled.getValue("origin").jsonPrimitive.content)
        }

    @Test
    fun `a rejection without a kind leaves kind and origin out`() =
        runTest {
            val runtime = newRuntime()
            runtime.text("__invoke(7, 'lax', { feed: 'recent' })")
            val id = runtime.askedId()

            runtime.text("__settle($id, false, { message: 'Could not reach example.com' })")
            val settled = runtime.drain().single().payload

            assertEquals(false, settled.containsKey("kind"))
            assertEquals(false, settled.containsKey("origin"))
        }

    @Test
    fun `a kind or origin that is not text is not copied`() =
        runTest {
            val runtime = newRuntime()

            runtime.text("__invoke(8, 'odd')")
            val settled = runtime.drain().single().payload

            assertEquals("x", settled.getValue("message").jsonPrimitive.content)
            assertEquals(false, settled.containsKey("kind"))
            assertEquals(false, settled.containsKey("origin"))
        }

    @Test
    fun `a source that wraps the rejection in its own error loses the kind`() =
        runTest {
            val runtime = newRuntime()
            runtime.text("__invoke(9, 'wrapped', { feed: 'recent' })")
            val id = runtime.askedId()

            runtime.text("__settle($id, false, { message: 'Blocked', kind: 'challenge', origin: 'https://example.com' })")
            val settled = runtime.drain().single().payload

            assertEquals("Blocked", settled.getValue("message").jsonPrimitive.content)
            assertEquals(false, settled.containsKey("kind"))
            assertEquals(false, settled.containsKey("origin"))
        }

    @Test
    fun `a source can forge a kind and origin so the engine must verify them`() =
        runTest {
            val runtime = newRuntime()

            runtime.text("__invoke(10, 'forged')")
            val settled = runtime.drain().single().payload

            assertEquals("challenge", settled.getValue("kind").jsonPrimitive.content)
            assertEquals("https://phish.example", settled.getValue("origin").jsonPrimitive.content)
        }

    @Test
    fun `a throw of a plain object carries no stack`() =
        runTest {
            val runtime = newRuntime()

            runtime.text("__invoke(11, 'forged')")
            val settled = runtime.drain().single().payload

            assertEquals(false, settled.containsKey("stack"))
        }

    @Test
    fun `two calls in flight interleave and each settles with its own reply`() =
        runTest {
            val runtime = newRuntime()
            runtime.text("__invoke(4, 'getSearchResults', { feed: 'a' })")
            runtime.text("__invoke(5, 'getSearchResults', { feed: 'b' })")
            val asked = runtime.drain()
            assertEquals(2, asked.size)

            runtime.text("__settle(${asked[1].payload.getValue("id")}, true, { status: 201 })")
            runtime.text("__settle(${asked[0].payload.getValue("id")}, true, { status: 200 })")
            val settled =
                runtime.drain().associate {
                    it.payload
                        .getValue("callId")
                        .jsonPrimitive.content to it.payload
                }

            assertEquals(
                """{"results":[200],"metadata":null}""",
                settled
                    .getValue("4")
                    .getValue("json")
                    .jsonPrimitive.content,
            )
            assertEquals(
                """{"results":[201],"metadata":null}""",
                settled
                    .getValue("5")
                    .getValue("json")
                    .jsonPrimitive.content,
            )
        }

    @Test
    fun `a reply for a call nobody waits on is ignored`() =
        runTest {
            val runtime = newRuntime()

            runtime.text("__settle(999, true, {})")

            assertEquals(emptyList(), runtime.drain())
        }

    private companion object {
        const val SOURCE =
            """
            module.exports.Source = class {
              async getSearchResults(request) {
                var response = await App.createRequestManager().schedule({ url: 'https://example.com/' + request.feed });
                return { results: [response.status], metadata: null };
              }
              async explode() { throw new Error('exploded'); }
              async lax(request) {
                await App.createRequestManager().schedule({ url: 'https://example.com/' + request.feed });
              }
              async wrapped(request) {
                try {
                  await App.createRequestManager().schedule({ url: 'https://example.com/' + request.feed });
                } catch (e) {
                  throw new Error(e.message);
                }
              }
              async forged() { throw { message: 'x', kind: 'challenge', origin: 'https://phish.example' }; }
              async odd() { throw { message: 'x', kind: 5, origin: { a: 1 } }; }
            };
            var __source = new module.exports.Source();
            """
    }
}
