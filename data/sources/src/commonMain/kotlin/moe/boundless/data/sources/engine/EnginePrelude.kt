package moe.boundless.data.sources.engine

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The JavaScript every engine evaluates before a source, and the small scripts the engine evaluates afterwards. A source
 * never calls Kotlin: it leaves messages in `__outbox` and the engine answers with [settle] and [fire]. See the design
 * document, "Host protocol" and "The host API surface".
 *
 * The prelude is plain ES2018 with no comments, because it is parsed on every load. It stays ASCII and free of two
 * hyphens in a row, which a test pins.
 */
internal object EnginePrelude {
    /** Reads the messages a script left and empties the outbox. Always its own evaluate: see `OutboxPump`. */
    const val DRAIN: String = "__drain()"

    private const val REQUIRED_METHODS_CHECK =
        " var required = ['getSearchResults', 'getMangaDetails', 'getChapters', 'getChapterDetails'];" +
            " for (var i = 0; i < required.length; i += 1) {" +
            " if (typeof globalThis.__source[required[i]] !== 'function') return 'false'; }" +
            " return 'true'; })()"

    /**
     * Instantiates the exported `Source` class and answers `true` when it has the four required methods. A constructor
     * that throws is a failed evaluate, a missing class or method is `false`.
     */
    const val READY_CHECK: String =
        "(function () {" +
            " var Source = module.exports.Source;" +
            " if (typeof Source !== 'function') return 'false';" +
            " globalThis.__source = new Source();" +
            REQUIRED_METHODS_CHECK

    /**
     * The method check of [READY_CHECK] on an instance that already exists. QuickJS fails an evaluate that leaves a
     * promise rejection unhandled even when the script did what it was asked, so after a failed [READY_CHECK] the engine
     * asks this to tell a constructor that threw from a constructor that merely left such a promise behind.
     */
    const val CHECK_SOURCE: String = "(function () { if (!globalThis.__source) return 'false';" + REQUIRED_METHODS_CHECK

    /** The source's synchronous `getSourceFeeds()` as JSON text, `[]` when it has none. */
    const val FEEDS: String =
        "(function () {" +
            " var source = globalThis.__source;" +
            " if (typeof source.getSourceFeeds !== 'function') return '[]';" +
            " return JSON.stringify(source.getSourceFeeds() || []); })()"

    /** Everything a script can reach before the libraries and the source are evaluated, with the settings snapshot. */
    fun bridge(settings: Map<String, String>): String {
        val snapshot = JsonObject(settings.mapValues { JsonPrimitive(it.value) }).toString()
        return PreludeSource.text + "var __settings = JSON.parse(" + JsonPrimitive(snapshot) + ");\n"
    }

    /** Starts `Source.<method>(...args)`. A null argument is `undefined`, as the contract says. */
    fun invoke(
        callId: Long,
        method: String,
        args: List<JsonElement?>,
    ): String {
        val tail = args.joinToString(separator = "") { ", " + (it?.toString() ?: "undefined") }
        return "__invoke($callId, ${JsonPrimitive(method)}$tail)"
    }

    /**
     * Whether call [callId] got past the synchronous start of its method. An evaluate of [invoke] that fails after that
     * point failed for something else, such as an unhandled rejection, and the call is still running.
     */
    fun entered(callId: Long): String = "__entered[$callId] === true"

    /** Whether the source has a function called [name]. */
    fun hasMethod(name: String): String = "typeof globalThis.__source[${JsonPrimitive(name)}] === 'function'"

    /** Settles the promise a script waits on. A null [value] is `undefined`. */
    fun settle(
        id: Long,
        ok: Boolean,
        value: JsonElement?,
    ): String = "__settle($id, $ok, ${value?.toString() ?: "undefined"})"

    /** The rejection a script sees for a refused host call: a plain object, because an `Error` loses its message in JSON. */
    fun reject(
        id: Long,
        kind: HostErrorKind,
        message: String,
        origin: String?,
    ): String {
        val fields = mutableMapOf<String, JsonElement>("message" to JsonPrimitive(message), "kind" to JsonPrimitive(kind.wire))
        if (origin != null) fields["origin"] = JsonPrimitive(origin)
        return settle(id, ok = false, value = JsonObject(fields))
    }

    /** Runs the `setTimeout` callback registered under [timerId]. */
    fun fire(timerId: Long): String = "__fire($timerId)"
}
