package moe.boundless.feature.settings.storage

/** What only the platform can measure and empty: the pictures the readers cached and the other files the app keeps. */
public interface StorageProbe {
    /** The bytes the picture caches take on disk. */
    public suspend fun readingCacheBytes(): Long

    /** The bytes of everything else the app keeps that is not a download or an import: its log, backups and custom covers. */
    public suspend fun otherBytes(): Long

    /** Empties the picture caches. A picture is fetched again the next time it is shown. */
    public suspend fun clearReadingCache()
}
