package moe.boundless.data.sources.engine

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The text the engine hands to a runtime, checked without running it. Behavior on real QuickJS is in `EnginePreludeTest`. */
class PreludeTest {
    private val prelude = EnginePrelude.bridge(emptyMap())

    @Test
    fun `the prelude defines the protocol functions and the globals a source may use`() {
        for (name in listOf("__send", "__drain", "__ask", "__settle", "__invoke", "__fire")) {
            assertTrue("function $name(" in prelude, "function $name")
        }
        for (name in listOf("atob", "console", "setTimeout", "clearTimeout", "App", "module", "exports")) {
            assertTrue(Regex("""\bvar $name\b""").containsMatchIn(prelude), "var $name")
        }
    }

    @Test
    fun `the prelude defines nothing a source must not have`() {
        for (name in listOf("fetch", "XMLHttpRequest", "Buffer", "btoa", "TextEncoder", "TextDecoder", "setInterval", "clearInterval")) {
            assertFalse(Regex("""\b(var|let|const|function)\s+$name\b""").containsMatchIn(prelude), name)
            assertFalse("globalThis.$name" in prelude, name)
        }
    }

    @Test
    fun `the prelude has the five console methods and every App function of the design`() {
        for (method in listOf("log", "info", "warn", "error", "debug")) assertTrue("$method: make('$method')" in prelude, method)
        for (
        member in
        listOf(
            "createRequestManager",
            "createRequest",
            "getSourceSetting",
            "createSourceStateManager",
            "descrambleImage",
            "requestBrowserVerification",
            "executeInWebView",
            "base64Encode",
            "base64Decode",
        )
        ) {
            assertTrue("$member:" in prelude, member)
        }
    }

    @Test
    fun `the prelude is ASCII with no dashes as punctuation and no template placeholders`() {
        assertTrue(prelude.all { it.code < 128 })
        assertFalse("-".repeat(2) in prelude)
        assertFalse('$' in prelude)
        assertTrue(EnginePrelude.READY_CHECK.all { it.code < 128 } && EnginePrelude.FEEDS.all { it.code < 128 })
    }

    @Test
    fun `the prelude sends every channel name the host protocol lists`() {
        for (
        channel in
        listOf(
            HostChannels.SETTLE,
            HostChannels.REQUEST,
            HostChannels.RATE_LIMIT,
            HostChannels.STATE_STORE,
            HostChannels.STATE_RETRIEVE,
            HostChannels.DESCRAMBLE,
            HostChannels.VERIFY,
            HostChannels.WEB_VIEW,
            HostChannels.CONSOLE,
            HostChannels.TIMER,
        )
        ) {
            assertTrue("'$channel'" in prelude, channel)
        }
    }

    @Test
    fun `the prelude rejects its own failures with the source kind and the two fixed messages`() {
        assertTrue(Regex("""kind: 'source'""").findAll(prelude).count() >= 3)
        assertTrue("The request needs a url." in prelude)
        assertTrue("The request could not be read." in prelude)
    }

    @Test
    fun `the settings snapshot is read with JSON parse from an escaped string`() {
        val script = EnginePrelude.bridge(mapOf("serverUrl" to "https://komga.example", "note" to "say \"hi\"\\n\nnow"))

        val json = """{"serverUrl":"https://komga.example","note":"say \"hi\"\\n\nnow"}"""
        val literal = JsonPrimitive(json).toString()
        assertTrue(script.endsWith("var __settings = JSON.parse($literal);\n"))
    }

    @Test
    fun `no settings is an empty object`() {
        assertTrue(prelude.endsWith("var __settings = JSON.parse(\"{}\");\n"))
    }

    @Test
    fun `a key that tries to leave the string stays inside it`() {
        val script = EnginePrelude.bridge(mapOf("\");evil();(\"" to "x"))

        val line = script.trimEnd().lines().last()
        assertTrue(Regex("""var __settings = JSON.parse\("(?:[^"\\]|\\.)*"\);""").matches(line), line)
    }

    @Test
    fun `invoke writes the call id the method and each argument as JSON with undefined for null`() {
        val script =
            EnginePrelude.invoke(
                7,
                "getSearchResults",
                listOf(JsonObject(mapOf("feed" to JsonPrimitive("recent"))), null, JsonNull, JsonPrimitive("a\"b")),
            )

        assertEquals("""__invoke(7, "getSearchResults", {"feed":"recent"}, undefined, null, "a\"b")""", script)
    }

    @Test
    fun `invoke with no arguments ends after the method`() {
        assertEquals("""__invoke(1, "getSearchTags")""", EnginePrelude.invoke(1, "getSearchTags", emptyList()))
    }

    @Test
    fun `a method name cannot break out of its string`() {
        assertEquals("""__invoke(1, "x\"); evil(\"")""", EnginePrelude.invoke(1, "x\"); evil(\"", emptyList()))
    }

    @Test
    fun `settle writes the id the flag and the value`() {
        assertEquals(
            """__settle(3, true, {"a":[1,2]})""",
            EnginePrelude.settle(
                3,
                true,
                JsonObject(
                    mapOf("a" to kotlinx.serialization.json.JsonArray(listOf(JsonPrimitive(1), JsonPrimitive(2)))),
                ),
            ),
        )
        assertEquals("__settle(3, true, undefined)", EnginePrelude.settle(3, true, null))
        assertEquals("__settle(3, true, null)", EnginePrelude.settle(3, true, JsonNull))
        assertEquals("""__settle(3, true, "text")""", EnginePrelude.settle(3, true, JsonPrimitive("text")))
    }

    @Test
    fun `a rejection is a plain object with the wire kind and an origin only when there is one`() {
        assertEquals(
            """__settle(5, false, {"message":"m","kind":"blocked"})""",
            EnginePrelude.reject(5, HostErrorKind.Blocked, "m", null),
        )
        assertEquals(
            """__settle(5, false, {"message":"m","kind":"challenge","origin":"https://a.example"})""",
            EnginePrelude.reject(5, HostErrorKind.Challenge, "m", "https://a.example"),
        )
    }

    @Test
    fun `fire and has method scripts`() {
        assertEquals("__fire(12)", EnginePrelude.fire(12))
        assertEquals("""typeof globalThis.__source["getChapterDates"] === 'function'""", EnginePrelude.hasMethod("getChapterDates"))
    }

    @Test
    fun `the outbox is drained with one fixed script`() {
        assertEquals("__drain()", EnginePrelude.DRAIN)
    }
}
