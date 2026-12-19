package moe.boundless.data.sources.http

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.data.sources.SourceLimits
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

/** Two bytes a character is the worst case of what a string body costs in memory. */
private const val BYTES_PER_CHARACTER = 2

/**
 * The key of a cached response: the URL **and the request headers**, names lower cased and sorted, so two sources, or two
 * `Authorization` values on one URL, never share an entry. Each part is written with its length in front, so no header
 * value can pass for a separator and make two different requests collide.
 */
internal fun responseCacheKey(
    url: String,
    headers: Map<String, String>,
): String =
    buildString {
        append(url.length).append(':').append(url)
        headers.entries
            .map { it.key.lowercase() to it.value }
            .sortedWith(compareBy({ it.first }, { it.second }))
            .forEach { (name, value) ->
                append(name.length).append(':').append(name)
                append(value.length).append(':').append(value)
            }
    }

/**
 * A short lived memory cache of successful responses: [ttl] (90 seconds), at most [maxEntries] entries and [maxBytes]
 * bytes, oldest inserted first out. It exists to absorb "reopen a feed a few seconds after leaving it", not to cache a
 * catalog. Entries leave the front as they expire, nothing ever scans the whole cache, and one body larger than the whole
 * cap is not kept. Age and recency coincide at this lifetime, so insertion order is the same as least recently used.
 *
 * Every call comes from many coroutines, so the entries sit behind a lock that nothing waits inside. [invalidateAll] must
 * be callable from anywhere without suspending, so it only raises a generation, and the next call under the lock drops
 * everything stored before it.
 */
internal class ResponseCache(
    private val clock: Clock,
    private val ttl: Duration = SourceLimits.responseCacheTtl,
    private val maxEntries: Int = SourceLimits.RESPONSE_CACHE_MAX_ENTRIES,
    private val maxBytes: Int = SourceLimits.RESPONSE_CACHE_MAX_BYTES,
) {
    private class Entry(
        val response: SourceResponse,
        val storedAt: Instant,
    ) {
        val bytes: Int = response.body.length * BYTES_PER_CHARACTER
    }

    private val lock = Mutex()
    private val entries = LinkedHashMap<String, Entry>()
    private var totalBytes = 0
    private var seenGeneration = 0
    private val wantedGeneration = MutableStateFlow(0)

    /** The response stored under [key] if it is younger than the lifetime. An expired entry is dropped. */
    suspend fun get(key: String): SourceResponse? =
        lock.withLock {
            applyInvalidation()
            val entry = entries[key] ?: return@withLock null
            if (isFresh(entry, clock.now())) return@withLock entry.response
            drop(key)
            null
        }

    /**
     * Keeps [response] as the newest entry, then drops expired entries from the front and the oldest beyond the caps. A body
     * bigger than the whole byte cap is not kept at all, and the key's earlier entry goes either way.
     */
    suspend fun put(
        key: String,
        response: SourceResponse,
    ) {
        lock.withLock {
            applyInvalidation()
            drop(key)
            val now = clock.now()
            val entry = Entry(response, now)
            if (entry.bytes > maxBytes) return@withLock
            entries[key] = entry
            totalBytes += entry.bytes
            while (entries.size > 1) {
                val oldest = entries.entries.first()
                val expired = !isFresh(oldest.value, now)
                val overCap = entries.size > maxEntries || totalBytes > maxBytes
                if (!expired && !overCap) break
                drop(oldest.key)
            }
        }
    }

    /** Forgets everything stored so far, from any thread, without waiting. */
    fun invalidateAll() {
        wantedGeneration.update { it + 1 }
    }

    /** How many entries are held now. For tests. */
    suspend fun entryCount(): Int =
        lock.withLock {
            applyInvalidation()
            entries.size
        }

    /** How many bytes the held entries are counted at. For tests. */
    suspend fun byteCount(): Int =
        lock.withLock {
            applyInvalidation()
            totalBytes
        }

    private fun applyInvalidation() {
        val wanted = wantedGeneration.value
        if (seenGeneration == wanted) return
        entries.clear()
        totalBytes = 0
        seenGeneration = wanted
    }

    // An entry stamped in the future (the clock went back) is treated as expired, never as living longer.
    private fun isFresh(
        entry: Entry,
        now: Instant,
    ): Boolean = (now - entry.storedAt) in Duration.ZERO..<ttl

    private fun drop(key: String) {
        val removed = entries.remove(key) ?: return
        totalBytes -= removed.bytes
    }
}
