package moe.boundless.data.sources.engine

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** The rest of the `App` functions of the prelude on real QuickJS: the protocol helpers, web view, state, descramble and verify. */
class EnginePreludeAppApiTest {
    private val unreadable = """["rejected",{"message":"The request could not be read.","kind":"source"}]"""

    @Test
    fun `send snapshots its payload so a later change does not alter what was sent`() =
        realTime {
            val h = PreludeHarness.create()

            assertEquals("true", h.text("var p = { a: 1 }; __send('x', p)"))
            h.text("p.a = 2")

            assertEquals("""{"a":1}""", h.single().payload.toString())
        }

    @Test
    fun `send of a payload that cannot be stringified sends nothing and says so`() =
        realTime {
            val h = PreludeHarness.create()

            assertEquals("false", h.text("var cycle = {}; cycle.me = cycle; __send('x', cycle)"))
            assertEquals("false", h.text("__send('x', { n: 1n })"))
            assertEquals("false", h.text("__send('x', undefined)"))
            h.assertOutboxEmpty()
            assertEquals("true", h.text("__send('x', {})"))
            assertEquals(1, h.drain().size)
        }

    @Test
    fun `ask of a payload that cannot be stringified rejects as a source error and keeps nothing pending`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("var cycle = {}; cycle.me = cycle; 0")

            assertEquals(unreadable, h.settled("__ask('request', cycle)").toString())
            assertEquals("0", h.text("Object.keys(__pending).length"))
            h.assertOutboxEmpty()
        }

    @Test
    fun `a settle resolves with the value and a failed settle rejects with the value itself`() =
        realTime {
            val h = PreludeHarness.create()
            h.text(
                "var results = []; __ask('a', {}).then(function (v) { results.push(['ok', v]); }); __ask('b', {}).catch(function (e) { results.push(['no', e]); });",
            )
            val ids = h.drain().map { it.payload.getValue("id").toString() }

            h.text("__settle(${ids[0]}, true, { status: 200 }); __settle(${ids[1]}, false, { message: 'm', kind: 'blocked' });")

            assertEquals("""[["ok",{"status":200}],["no",{"message":"m","kind":"blocked"}]]""", h.json("results").toString())
            assertEquals("0", h.text("Object.keys(__pending).length"))
        }

    @Test
    fun `a settle for an unknown id is ignored`() =
        realTime {
            val h = PreludeHarness.create()

            assertEquals(null, h.text("__settle(404, true, 1)"))
            assertEquals(null, h.text("__settle('toString', true, 1)"))
        }

    @Test
    fun `executeInWebView defaults its timeout to 45 seconds and coerces the flag`() =
        realTime {
            val h = PreludeHarness.create()
            val cases =
                listOf(
                    "{ url: 'https://a.example/' }" to ("45000" to false),
                    "{ timeoutMs: 0 }" to ("45000" to false),
                    "{ timeoutMs: null }" to ("45000" to false),
                    "{ timeoutMs: 60000, runBeforePageScripts: 1 }" to ("60000" to true),
                    "{ runBeforePageScripts: 'yes' }" to ("45000" to true),
                    "{ runBeforePageScripts: 0 }" to ("45000" to false),
                )

            for ((options, expected) in cases) {
                h.text("App.executeInWebView($options)")
                val message = h.single()
                assertEquals(HostChannels.WEB_VIEW, message.channel)
                assertEquals(expected.first, message.payload.getValue("timeoutMs").toString(), options)
                assertEquals(
                    expected.second,
                    message.payload
                        .getValue("runBeforePageScripts")
                        .jsonPrimitive.booleanOrNull,
                    options,
                )
            }
        }

    @Test
    fun `executeInWebView forwards the page the base address and the script`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("App.executeInWebView({ html: '<p>x</p>', baseUrl: 'https://a.example/', script: '1 + 1' })")

            val payload = h.single().payload

            assertEquals("<p>x</p>", payload.textOrNull("html"))
            assertEquals("https://a.example/", payload.textOrNull("baseUrl"))
            assertEquals("1 + 1", payload.textOrNull("script"))
            assertFalse(payload.containsKey("url"))
        }

    @Test
    fun `the web view descramble and verify functions reject instead of throwing when given nothing`() =
        realTime {
            val h = PreludeHarness.create()

            assertEquals(unreadable, h.settled("App.executeInWebView()").toString())
            assertEquals(unreadable, h.settled("App.descrambleImage()").toString())
            assertEquals(unreadable, h.settled("App.requestBrowserVerification()").toString())
        }

    @Test
    fun `descrambleImage sends the bytes and the headers with an empty default`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("App.descrambleImage({ base64: 'AAEC' })")
            h.text("App.descrambleImage({ base64: 'AAEC', headers: { 'x-enc-seed': '5' } })")

            val payloads = h.drain().map { it.payload }

            assertEquals("""{"base64":"AAEC","headers":{},"id":1}""", payloads[0].toString())
            assertEquals("""{"base64":"AAEC","headers":{"x-enc-seed":"5"},"id":2}""", payloads[1].toString())
        }

    @Test
    fun `requestBrowserVerification sends the address`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("App.requestBrowserVerification({ url: 'https://a.example/check' })")

            val message = h.single()

            assertEquals(HostChannels.VERIFY, message.channel)
            assertEquals("""{"url":"https://a.example/check","id":1}""", message.payload.toString())
        }

    @Test
    fun `state store and retrieve send the key and the value`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("var state = App.createSourceStateManager(); state.store('session', { token: 'abc' }); state.retrieve('session');")

            val messages = h.drain()

            assertEquals(listOf(HostChannels.STATE_STORE, HostChannels.STATE_RETRIEVE), messages.map { it.channel })
            assertEquals("""{"key":"session","value":{"token":"abc"},"id":1}""", messages[0].payload.toString())
            assertEquals("""{"key":"session","id":2}""", messages[1].payload.toString())
        }

    @Test
    fun `a stored null is kept and an undefined value leaves the key out`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("var state = App.createSourceStateManager(); state.store('a', null); state.store('b', undefined);")

            val payloads = h.drain().map { it.payload }

            assertEquals(JsonNull, payloads[0]["value"])
            assertFalse(payloads[1].containsKey("value"))
        }

    @Test
    fun `retrieve resolves what the host says and undefined for nothing`() =
        realTime {
            val h = PreludeHarness.create()
            h.text(
                "var got = []; var state = App.createSourceStateManager();" +
                    "state.retrieve('a').then(function (v) { got.push(v); });" +
                    "state.retrieve('b').then(function (v) { got.push(typeof v); });",
            )
            val ids = h.drain().map { it.payload.getValue("id").toString() }

            h.text("__settle(${ids[0]}, true, { n: 1 }); __settle(${ids[1]}, true, undefined);")

            assertEquals("""[{"n":1},"undefined"]""", h.json("got").toString())
        }

    @Test
    fun `a state store the host refuses rejects with its kind and message`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("var out; App.createSourceStateManager().store('k', 1).catch(function (e) { out = e; });")
            val id =
                h
                    .single()
                    .payload
                    .getValue("id")
                    .toString()

            h.text("__settle($id, false, { message: 'Secure storage is locked.', kind: 'source' })")

            assertEquals("""{"message":"Secure storage is locked.","kind":"source"}""", h.json("out").toString())
        }

    @Test
    fun `getSourceSetting does not touch the outbox`() =
        realTime {
            val h = PreludeHarness.create(settings = mapOf("a" to "1"))
            h.text("App.getSourceSetting('a')")

            h.assertOutboxEmpty()
        }

    @Test
    fun `App lists what this app does beyond the base format`() =
        realTime {
            val h = PreludeHarness.create()

            assertEquals("descramble-recipe", h.text("App.capabilities.join(',')"))
        }
}
