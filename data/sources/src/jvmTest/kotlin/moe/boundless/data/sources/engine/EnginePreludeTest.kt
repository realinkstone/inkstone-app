package moe.boundless.data.sources.engine

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.js.JsLibraries
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The prelude on real QuickJS: base64, timers, console, settings and the names a source must not have. */
class EnginePreludeTest {
    // atob and base64

    @Test
    fun `atob decodes base64 to one character per byte`() =
        realTime {
            val h = PreludeHarness.create()

            assertEquals("Hello", h.text("atob('SGVsbG8=')"))
            assertEquals("[255,238]", h.codes("atob('/+4=')"))
        }

    @Test
    fun `atob tolerates missing padding and characters outside the alphabet`() =
        realTime {
            val h = PreludeHarness.create()

            assertEquals("Hello", h.text("atob('SGVsbG8')"))
            assertEquals("Hello", h.text("atob(' SGVs\\nbG8= ')"))
            assertEquals("Hello", h.text("atob('SGVs*bG8=')"))
        }

    @Test
    fun `atob has no UTF-8 step so binary data survives`() =
        realTime {
            val h = PreludeHarness.create()

            assertEquals("[195,169]", h.codes("atob('w6k=')"))
        }

    @Test
    fun `atob ignores a single dangling character`() =
        realTime {
            val h = PreludeHarness.create()

            assertEquals("Hel", h.text("atob('SGVsb')"))
            assertEquals("", h.text("atob('A')"))
            assertEquals("", h.text("atob('')"))
        }

    @Test
    fun `atob decodes a long string in chunks`() =
        realTime {
            val h = PreludeHarness.create()

            assertEquals("100002", h.text("atob('QUJD'.repeat(33334)).length"))
            assertEquals("ABCABC", h.text("atob('QUJD'.repeat(33334)).slice(99996, 100002)"))
        }

    @Test
    fun `base64Encode writes the UTF-8 bytes with padding`() =
        realTime {
            val h = PreludeHarness.create()

            assertEquals("aMOpbGxv", h.text("App.base64Encode('h\\u00e9llo')"))
            assertEquals("", h.text("App.base64Encode('')"))
            assertEquals("YQ==", h.text("App.base64Encode('a')"))
            assertEquals("YWI=", h.text("App.base64Encode('ab')"))
            assertEquals("YWJj", h.text("App.base64Encode('abc')"))
        }

    @Test
    fun `base64Decode reads UTF-8 and tolerates missing padding`() =
        realTime {
            val h = PreludeHarness.create()

            assertEquals("h" + eAcute + "llo", h.text("App.base64Decode('aMOpbGxv')"))
            assertEquals("a", h.text("App.base64Decode('YQ')"))
            assertEquals("a", h.text("App.base64Decode('Y Q = =')"))
        }

    @Test
    fun `base64Decode of invalid UTF-8 throws a URIError`() =
        realTime {
            val h = PreludeHarness.create()

            val name = h.text("(function () { try { App.base64Decode('/w=='); return 'none'; } catch (e) { return e.name; } })()")

            assertEquals("URIError", name)
        }

    @Test
    fun `cheerio loads after the prelude and decodes entities through atob`() =
        realTime {
            val h = PreludeHarness.create()
            h.text(JsLibraries.cheerio())

            val text = h.text("cheerio.load('<p>a &amp; b &eacute; &#x41;</p>')('p').text()")

            assertEquals("a & b " + eAcute + " A", text)
        }

    @Test
    fun `crypto-js loads after the prelude`() =
        realTime {
            val h = PreludeHarness.create()
            h.text(JsLibraries.cryptoJs())

            assertEquals("5d41402abc4b2a76b9719d911017c592", h.text("CryptoJS.MD5('hello').toString()"))
        }

    // Settings

    @Test
    fun `a setting comes back as the string the reader set`() =
        realTime {
            val h = PreludeHarness.create(settings = mapOf("serverUrl" to "https://komga.example"))

            assertEquals("https://komga.example", h.text("App.getSourceSetting('serverUrl')"))
        }

    @Test
    fun `a setting never set is undefined and inherited names are not settings`() =
        realTime {
            val h = PreludeHarness.create(settings = mapOf("a" to "1"))

            assertEquals("undefined", h.text("typeof App.getSourceSetting('missing')"))
            for (name in listOf("toString", "constructor", "__proto__", "hasOwnProperty")) {
                assertEquals("undefined", h.text("typeof App.getSourceSetting('$name')"), name)
            }
        }

    @Test
    fun `settings with quotes backslashes line breaks and line separators survive`() =
        realTime {
            val value = unusualText()
            val h = PreludeHarness.create(settings = mapOf("k\"ey" to value))

            assertEquals(JsonPrimitive(value), h.json("App.getSourceSetting('k\\\"ey')"))
        }

    // Timers

    @Test
    fun `setTimeout asks the engine to wait and returns an id`() =
        realTime {
            val h = PreludeHarness.create()

            assertEquals("1", h.text("setTimeout(function () {}, 1500)"))
            assertEquals("2", h.text("setTimeout(function () {}, 10)"))

            val messages = h.drain()
            assertEquals(listOf(HostChannels.TIMER, HostChannels.TIMER), messages.map { it.channel })
            assertEquals("""{"id":1,"ms":1500}""", messages[0].payload.toString())
            assertEquals("""{"id":2,"ms":10}""", messages[1].payload.toString())
        }

    @Test
    fun `a delay that is missing negative or not a number is zero and a huge one is capped`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("setTimeout(function () {})")
            h.text("setTimeout(function () {}, -5)")
            h.text("setTimeout(function () {}, 'abc')")
            h.text("setTimeout(function () {}, 12.9)")
            h.text("setTimeout(function () {}, 1e12)")

            val delays = h.drain().map { it.payload.getValue("ms").toString() }

            assertEquals(listOf("0", "0", "0", "12", "2147483647"), delays)
        }

    @Test
    fun `a fired timer runs its callback once with the extra arguments`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("var got = 0; var calls = 0; setTimeout(function (a, b) { got = a + b; calls += 1; }, 10, 1, 2)")
            h.drain()

            h.text("__fire(1)")
            h.text("__fire(1)")

            assertEquals("3", h.text("got"))
            assertEquals("1", h.text("calls"))
        }

    @Test
    fun `clearTimeout cancels and a later fire does nothing`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("var ran = false; var id = setTimeout(function () { ran = true; }, 50); clearTimeout(id);")

            val messages = h.drain()
            h.text("__fire(1)")

            assertEquals(listOf("""{"id":1,"ms":50}""", """{"id":1,"cancel":true}"""), messages.map { it.payload.toString() })
            assertEquals("false", h.text("ran"))
        }

    @Test
    fun `clearTimeout of an unknown or finished timer sends nothing`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("clearTimeout(99); clearTimeout(undefined); var id = setTimeout(function () {}, 0);")
            h.drain()
            h.text("__fire(1); clearTimeout(1);")

            h.assertOutboxEmpty()
        }

    @Test
    fun `a callback that is not a function is a TypeError`() =
        realTime {
            val h = PreludeHarness.create()

            assertEquals("TypeError", h.text("(function () { try { setTimeout('code', 0); } catch (e) { return e.name; } })()"))
            h.assertOutboxEmpty()
        }

    @Test
    fun `a callback that throws is reported through console error and does not escape`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("setTimeout(function () { throw new Error('boom'); }, 0)")
            h.drain()

            h.text("__fire(1)")

            val reported = h.single()
            assertEquals(HostChannels.CONSOLE, reported.channel)
            assertEquals("error", reported.payload.textOrNull("level"))
            assertEquals("Uncaught error in a setTimeout callback: boom", reported.payload.textOrNull("text"))
        }

    @Test
    fun `a callback that returns a rejected promise is reported too`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("setTimeout(function () { return Promise.reject(new Error('late')); }, 0)")
            h.drain()

            h.text("__fire(1)")

            assertEquals("Uncaught error in a setTimeout callback: late", h.single().payload.textOrNull("text"))
        }

    // Console

    @Test
    fun `every console method sends its level and the text`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("console.log('a'); console.info('b'); console.warn('c'); console.error('d'); console.debug('e');")

            val lines = h.drain().map { it.payload.textOrNull("level") to it.payload.textOrNull("text") }

            assertEquals(listOf("log" to "a", "info" to "b", "warn" to "c", "error" to "d", "debug" to "e"), lines)
        }

    @Test
    fun `console joins its arguments with spaces and writes objects as JSON`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("console.log('a', 1, {b: 2}, [3], null, undefined, true)")

            assertEquals("""a 1 {"b":2} [3] null undefined true""", h.single().payload.textOrNull("text"))
        }

    @Test
    fun `console shows an error with its message`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("console.error(new Error('bad'))")

            val text =
                h
                    .single()
                    .payload
                    .textOrNull("text")
                    .orEmpty()

            assertTrue(text.startsWith("Error: bad"), text)
        }

    @Test
    fun `console never throws whatever it is given`() =
        realTime {
            val h = PreludeHarness.create()
            h.text("var loop = {}; loop.self = loop; console.log(loop);")
            h.text("var worse = {}; worse.self = worse; worse.toString = function () { throw new Error('no'); }; console.log(worse);")

            val lines = h.drain().map { it.payload.textOrNull("text") }

            assertEquals(listOf("[object Object]", ""), lines)
        }

    // What a source must not have, and what it must

    @Test
    fun `none of the browser and node globals a source might expect exists`() =
        realTime {
            val h = PreludeHarness.create()

            for (name in listOf(
                "fetch",
                "XMLHttpRequest",
                "Buffer",
                "btoa",
                "TextEncoder",
                "TextDecoder",
                "setInterval",
                "clearInterval",
            )) {
                assertEquals("undefined", h.text("typeof $name"), name)
            }
        }

    @Test
    fun `the globals a source may use exist`() =
        realTime {
            val h = PreludeHarness.create()

            for (name in listOf("module", "exports", "atob", "console", "setTimeout", "clearTimeout", "App")) {
                assertTrue(h.text("typeof $name") != "undefined", name)
            }
            assertEquals("true", h.text("module.exports === exports"))
            assertEquals(JsonArray(listOf("log", "info", "warn", "error", "debug").map(::JsonPrimitive)), h.json("Object.keys(console)"))
        }

    private val eAcute = Char(0xE9)
}
