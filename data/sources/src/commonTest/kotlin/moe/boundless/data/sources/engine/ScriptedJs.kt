package moe.boundless.data.sources.engine

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome

/**
 * The script side of the protocol, played by a test. It answers the scripts an engine evaluates the way the real prelude
 * would, and keeps an outbox the engine reads with `__drain()`. A test makes a script send a message with [send], or a
 * call finish with [returned] and [threw], usually from [onInvoke] or [onSettle].
 */
internal class ScriptedJs(
    var ready: Outcome<String?> = Outcome.Success("true"),
    var feeds: Outcome<String?> = Outcome.Success("[]"),
    var methods: Set<String> = emptySet(),
    /** Fails every evaluate that is none of the known scripts, such as the source's own code. */
    var failOthers: AppError? = null,
    /** Fails every `__invoke` after the script ran, as QuickJS does for an unhandled rejection or an interrupted script. */
    var failInvoke: AppError? = null,
    /** What the check of an existing instance answers, used after a failed ready check. */
    var checkSource: Outcome<String?> = Outcome.Success("true"),
    /** Fails every `__settle` after the script ran, as QuickJS does for a reaction that leaves a rejection unhandled. */
    var failSettle: AppError? = null,
    /** Fails any script for which it answers an error, before anything else is done with it. */
    var failWhen: (String) -> AppError? = { null },
) {
    /** One `__invoke` the engine evaluated. */
    data class Invocation(
        val callId: Long,
        val method: String,
        val script: String,
    )

    private val outbox = mutableListOf<JsonElement>()

    /** Every script evaluated, in order. */
    val scripts = mutableListOf<String>()
    val invocations = mutableListOf<Invocation>()

    /** The `__settle` scripts, as text. */
    val settles = mutableListOf<String>()
    val fired = mutableListOf<Long>()

    /** The call ids whose method got past its synchronous start, as `__entered` would say. */
    val entered = mutableSetOf<Long>()
    var onInvoke: (Invocation) -> Unit = {}

    /** Called with the id and the whole script of every `__settle` the engine evaluates. */
    var onSettle: (id: Long, script: String) -> Unit = { _, _ -> }
    var onFire: (Long) -> Unit = {}

    /** Called with the call id of every `__entered` check, before it answers. */
    var onEntered: (Long) -> Unit = {}

    /** Called with each script that is none of the known ones, before [failOthers] applies. May throw. */
    var onOther: (String) -> Unit = {}

    fun send(
        channel: String,
        payload: JsonObject,
    ) {
        outbox += JsonObject(mapOf("c" to JsonPrimitive(channel), "p" to payload))
    }

    /** Puts [json] in the outbox as it is, for a script that sends something other than `{c, p}`. */
    fun sendRaw(json: String) {
        outbox += Json.parseToJsonElement(json)
    }

    /** The call resolved with [json], the text `JSON.stringify` made, or with `undefined` when null. */
    fun returned(
        callId: Long,
        json: String?,
    ) {
        val fields = mutableMapOf("callId" to JsonPrimitive(callId), "ok" to JsonPrimitive(true))
        if (json != null) fields["json"] = JsonPrimitive(json)
        send(HostChannels.SETTLE, JsonObject(fields))
    }

    /** The call threw. Null fields are left out, as the prelude leaves them out. */
    fun threw(
        callId: Long,
        message: String,
        stack: String? = null,
        kind: String? = null,
        origin: String? = null,
    ) {
        val fields = mutableMapOf("callId" to JsonPrimitive(callId), "ok" to JsonPrimitive(false), "message" to JsonPrimitive(message))
        stack?.let { fields["stack"] = JsonPrimitive(it) }
        kind?.let { fields["kind"] = JsonPrimitive(it) }
        origin?.let { fields["origin"] = JsonPrimitive(it) }
        send(HostChannels.SETTLE, JsonObject(fields))
    }

    fun respond(script: String): Outcome<String?> {
        scripts += script
        failWhen(script)?.let { return Outcome.Failure(it) }
        return when {
            script == EnginePrelude.DRAIN -> {
                Outcome.Success(JsonArray(outbox.toList()).toString().also { outbox.clear() })
            }

            script == EnginePrelude.READY_CHECK -> {
                ready
            }

            script == EnginePrelude.FEEDS -> {
                feeds
            }

            script == EnginePrelude.CHECK_SOURCE -> {
                checkSource
            }

            script.startsWith("__entered[") -> {
                enteredCheck(script)
            }

            script.startsWith("__invoke(") -> {
                invoke(script)
            }

            script.startsWith("__settle(") -> {
                settle(script)
            }

            script.startsWith("__fire(") -> {
                fire(script)
            }

            script.startsWith("typeof globalThis.__source[") -> {
                hasMethod(script)
            }

            else -> {
                onOther(script)
                failOthers?.let { Outcome.Failure(it) } ?: Outcome.Success(null)
            }
        }
    }

    private fun invoke(script: String): Outcome<String?> {
        val match = INVOKE.matchEntire(script) ?: return Outcome.Failure(AppError.Source("Unreadable invoke: $script"))
        val invocation = Invocation(match.groupValues[1].toLong(), match.groupValues[2], script)
        invocations += invocation
        onInvoke(invocation)
        failInvoke?.let { return Outcome.Failure(it) }
        return Outcome.Success(null)
    }

    private fun settle(script: String): Outcome<String?> {
        settles += script
        onSettle(SETTLE_ID.find(script)!!.groupValues[1].toLong(), script)
        failSettle?.let { return Outcome.Failure(it) }
        return Outcome.Success(null)
    }

    private fun fire(script: String): Outcome<String?> {
        val id = script.removePrefix("__fire(").removeSuffix(")").toLong()
        fired += id
        onFire(id)
        return Outcome.Success(null)
    }

    private fun enteredCheck(script: String): Outcome<String?> {
        val id = script.removePrefix("__entered[").substringBefore("]").toLong()
        onEntered(id)
        return Outcome.Success((id in entered).toString())
    }

    private fun hasMethod(script: String): Outcome<String?> {
        val name = script.removePrefix("typeof globalThis.__source[\"").substringBefore("\"]")
        return Outcome.Success((name in methods).toString())
    }

    private companion object {
        val INVOKE = Regex("""__invoke\((\d+), "((?:[^"\\]|\\.)*)"(?:, .*)?\)""", RegexOption.DOT_MATCHES_ALL)
        val SETTLE_ID = Regex("""__settle\((-?\d+),""")
    }
}
