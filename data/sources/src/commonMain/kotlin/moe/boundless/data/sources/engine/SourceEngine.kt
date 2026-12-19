package moe.boundless.data.sources.engine

import kotlinx.serialization.json.JsonElement
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceFeed

/** Everything needed to start one source: its code and the reader's setting values at this moment. */
internal data class SourceEngineSpec(
    val sourceId: String,
    val sourceName: String,
    /** The source's `index.js`, exactly as the repository published it. */
    val sourceCode: String,
    /** A snapshot taken at load. A changed setting is picked up by loading a new engine. */
    val settings: Map<String, String>,
)

/**
 * One loaded source: its own JavaScript runtime with the libraries, the `App` host API and the source's `Source`
 * class instantiated. Calls may overlap; they interleave at JavaScript's await points.
 */
internal interface SourceEngine {
    val sourceId: String

    /**
     * True once the engine gave up on its runtime (a script it could not stop kept it busy) and will answer no more calls.
     * The runtime then drops it and the next call builds a fresh one.
     */
    val isDead: Boolean get() = false

    /** The browse sections the source declared with `getSourceFeeds()`, read once at load. Empty when it has none. */
    val feeds: List<SourceFeed>

    /** Whether the source implements an optional method, such as `getSearchTags` or `getChapterDates`. */
    suspend fun hasMethod(name: String): Boolean

    /**
     * Calls `Source.<method>(...args)` and returns what it resolved with as JSON, or null for `null` and `undefined`.
     * A null element in [args] is passed as `undefined`. Bounded by the call timeout. A rejection, a throw, a timeout
     * and a closed engine are failures: see the design document, "Error mapping".
     */
    suspend fun call(
        method: String,
        args: List<JsonElement?>,
    ): Outcome<JsonElement?>

    /**
     * Headers this source sent to [origin] on its latest request that had any, minus the ones that describe a request's
     * own shape. Recorded before the request goes out and whatever its status, as the Flutter app did. Fills in the
     * headers of images a source returned without any.
     */
    suspend fun knownHeaders(origin: String): Map<String, String>?

    /**
     * Stops new calls at once and releases the runtime when the last call in flight finishes, so a call is never torn
     * down halfway. Safe to call twice.
     */
    suspend fun close()
}

/** Starts engines. */
internal fun interface SourceEngineLoader {
    /**
     * Creates a runtime, defines `atob` and the host API, evaluates the libraries and the source, and checks that its
     * `Source` class has `getSearchResults`, `getMangaDetails`, `getChapters` and `getChapterDetails`.
     */
    suspend fun load(spec: SourceEngineSpec): Outcome<SourceEngine>
}
