package moe.boundless.kmp.series.accent

/**
 * The small memory of cover seeds (the Flutter `CoverPaletteExtractor` cache): the most recent [capacity] covers by their key,
 * so a title opened again gets its accent at once. A read counts as a use. Safe to call from any thread.
 */
internal class CoverSeedCache(
    private val capacity: Int = MAX_ENTRIES,
) {
    private val entries =
        object : LinkedHashMap<String, Int>(INITIAL_CAPACITY, LOAD_FACTOR, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>): Boolean = size > capacity
        }

    /** The seed kept for [key], or null. */
    @Synchronized
    fun get(key: String): Int? = entries[key]

    /** Keeps [seed] for [key], dropping the least recently used cover when the cache is full. */
    @Synchronized
    fun put(
        key: String,
        seed: Int,
    ) {
        entries[key] = seed
    }

    /** How many covers are kept. */
    @Synchronized
    fun size(): Int = entries.size

    /** The numbers of the cache. */
    companion object {
        /** The Flutter cache holds 60. */
        const val MAX_ENTRIES = 60
        private const val INITIAL_CAPACITY = 16
        private const val LOAD_FACTOR = 0.75f
    }
}
