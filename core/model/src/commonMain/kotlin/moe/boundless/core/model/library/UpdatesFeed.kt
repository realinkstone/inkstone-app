package moe.boundless.core.model.library

/**
 * The Recent Updates options (the Flutter `UpdatesFeedPreferencesStore`): how many titles the feed keeps and whether it is headed by
 * day. They travel with backups under `updates_feed_preferences_store_v1`; the clear marker does not (it is [UpdatesFeedClear]).
 */
public data class UpdatesFeedSettings(
    /** The most titles the feed lists. One of [LIMITS]. */
    val limit: Int = DEFAULT_LIMIT,
    /** Head each day with Today, Yesterday and so on. */
    val groupByDate: Boolean = true,
) {
    /** The choices of the limit. */
    public companion object {
        public val LIMITS: List<Int> = listOf(50, 100, 200, 500, 1000)
        public const val DEFAULT_LIMIT: Int = 200

        /** [value] when it is one of the choices, else the default. */
        public fun limitOf(value: Int?): Int = value?.takeIf { it in LIMITS } ?: DEFAULT_LIMIT
    }
}

/** What Clear Updates Feed does to the list: titles whose latest chapter is not newer than [clearedAt] are not listed. */
public object UpdatesFeedClear {
    /** Whether a title whose latest chapter came at [latestChapterAt] is listed after a clear at [clearedAt] (zero for never). */
    public fun lists(
        latestChapterAt: Long,
        clearedAt: Long,
    ): Boolean = clearedAt <= 0L || latestChapterAt > clearedAt
}
