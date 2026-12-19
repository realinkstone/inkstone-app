package moe.boundless.core.model

/** How much disk the pictures a reader has seen may keep, chosen in Storage. The least recently used go first. */
public enum class ReadingCacheLimit(
    /** The words the picker shows. */
    public val label: String,
    /** The most it keeps, or null for no limit. */
    public val bytes: Long?,
) {
    Mb100("100 MB", 100_000_000L),
    Mb500("500 MB", 500_000_000L),
    Gb1("1 GB", 1_000_000_000L),
    Gb3("3 GB", 3_000_000_000L),
    Gb10("10 GB", 10_000_000_000L),
    Unrestricted("Unrestricted", null),
    ;

    /** The name stored in the preferences. */
    public val stored: String get() = name.lowercase()

    public companion object {
        /** What a fresh install keeps. */
        public val Default: ReadingCacheLimit = Gb1

        /** The most a disk cache is asked to hold when there is no limit: a figure no phone reaches. */
        public const val UNLIMITED_CAP_BYTES: Long = 1L shl 40

        public fun ofStored(name: String?): ReadingCacheLimit = entries.firstOrNull { it.stored == name } ?: Default
    }

    /** The size to give a cache: the limit, or a very large cap when there is none. */
    public val cacheBytes: Long get() = bytes ?: UNLIMITED_CAP_BYTES
}
