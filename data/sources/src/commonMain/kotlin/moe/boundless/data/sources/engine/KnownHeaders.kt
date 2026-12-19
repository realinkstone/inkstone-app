package moe.boundless.data.sources.engine

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Remembers the headers that worked for each origin a source called. Many sources attach an auth header to their JSON
 * calls but not to the image URLs they return, because their contract never required it, and a media server gates both
 * behind one credential. Reusing what worked for the origin fixes that without baking a source into the app.
 *
 * Headers that describe a request's own shape are not kept: an `Accept: application/json` copied onto an image request
 * made a real server answer 406.
 */
internal class KnownHeaders {
    private val lock = Mutex()
    private val byOrigin = mutableMapOf<String, Map<String, String>>()

    /** Keeps [headers] for [origin] minus the shape headers. Nothing left means nothing is kept. */
    suspend fun record(
        origin: String,
        headers: Map<String, String>,
    ) {
        val reusable = headers.filterKeys { it.lowercase() !in SHAPE_HEADERS }
        if (reusable.isEmpty()) return
        lock.withLock { byOrigin[origin] = reusable }
    }

    suspend fun forOrigin(origin: String): Map<String, String>? = lock.withLock { byOrigin[origin] }

    private companion object {
        val SHAPE_HEADERS = setOf("accept", "content-type", "content-length", "accept-encoding")
    }
}
