package moe.boundless.data.sources.engine

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.js.JsRuntime
import moe.boundless.core.testing.quickJsRuntimeFactory
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds

/**
 * Runs a test body in real time. The engine bounds a call with a 270 second timeout, and `runTest` would skip that
 * virtual time the moment the test waits on QuickJS's own thread, so the real engine tests do not use it.
 */
internal fun realTime(block: suspend CoroutineScope.() -> Unit) {
    runBlocking { withTimeout(60.seconds) { block() } }
}

/** A real QuickJS runtime with the prelude evaluated, driven by a test that plays the engine by hand. */
internal class PreludeHarness(
    val runtime: JsRuntime,
) {
    /** Evaluates and expects success. */
    suspend fun text(script: String): String? = assertIs<Outcome.Success<String?>>(runtime.evaluate(script)).value

    suspend fun failure(script: String): AppError = assertIs<Outcome.Failure>(runtime.evaluate(script)).error

    /** `JSON.stringify(expression)` parsed back, so a test compares values and not spellings. */
    suspend fun json(expression: String): JsonElement = Json.parseToJsonElement(checkNotNull(text("JSON.stringify($expression)")))

    /** The character codes of [expression], a string, as JSON text. */
    suspend fun codes(expression: String): String =
        json("Array.prototype.map.call($expression, function (c) { return c.charCodeAt(0); })").toString()

    /** The messages the engine would read now. */
    suspend fun drain(): List<HostMessage> = decodeOutbox(checkNotNull(text(EnginePrelude.DRAIN)))

    /** The only message the engine would read now. */
    suspend fun single(): HostMessage = drain().single()

    suspend fun assertOutboxEmpty() = assertEquals(emptyList(), drain())

    /** Starts [expression], a promise, and returns `["resolved", value]` or `["rejected", reason]` once its jobs have run. */
    suspend fun settled(expression: String): JsonElement {
        text("var out; ($expression).then(function (v) { out = ['resolved', v]; }, function (e) { out = ['rejected', e]; });")
        return json("out")
    }

    suspend fun close() = runtime.close()

    companion object {
        /** A runtime with the prelude, and with [source] evaluated and checked when given. */
        suspend fun create(
            settings: Map<String, String> = emptyMap(),
            source: String? = null,
        ): PreludeHarness {
            val runtime = assertIs<Outcome.Success<JsRuntime>>(quickJsRuntimeFactory().create()).value
            val harness = PreludeHarness(runtime)
            harness.text(EnginePrelude.bridge(settings))
            if (source != null) {
                harness.text(source)
                assertEquals("true", harness.text(EnginePrelude.READY_CHECK))
            }
            return harness
        }
    }
}

internal fun JsonElement.string(key: String): String = jsonObject.getValue(key).jsonPrimitive.content

/**
 * Text that has broken script embedding before: quotes, a backslash, a line break, the two line separators JavaScript used
 * to read as the end of a line, an accented letter, an emoji as a surrogate pair, a closing script tag and a template
 * placeholder. Built from code points so the source file holds no invisible characters.
 */
internal fun unusualText(): String =
    buildString {
        append("a\"b\\c\nd")
        append(Char(0x2028))
        append(Char(0x2029))
        append("f")
        append(Char(0xE9))
        append(Char(0xD83D))
        append(Char(0xDE00))
        append(" </script> \${x}")
    }
