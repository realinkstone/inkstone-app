package moe.boundless.feature.settings.storage

import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.ReadingCacheLimit

/** One kind of file the app keeps. */
public enum class StorageBucket {
    Downloads,
    Imports,
    Images,

    /** The page lists and the text of the chapters a reader opened, kept so a reopened chapter is instant and works offline. */
    Chapters,
    Other,
}

/** What one bucket takes. */
public data class StorageRow(
    val bucket: StorageBucket,
    val bytes: Long,
)

/** Everything the Storage page shows. */
public data class StorageUiState(
    val isLoaded: Boolean = false,
    /** Every bucket that has something in it, largest first. */
    val rows: List<StorageRow> = emptyList(),
    val totalBytes: Long = 0,
    /** What the picture caches take, the figure the Reading Cache limit is held to. */
    val readingCacheBytes: Long = 0,
    val limit: ReadingCacheLimit = ReadingCacheLimit.Default,
    val limits: List<ReadingCacheLimit> = ReadingCacheLimit.entries,
    val isClearing: Boolean = false,
    val message: UserMessage? = null,
    /** Titles the merged catalogue holds, every source's copy counted. */
    val catalogueTitles: Int = 0,
    /** Whether the app reads every page of the sources' lists in the background while it is open. */
    val buildWholeCatalogue: Boolean = true,
)

/** What the reader can do on the Storage page. */
public sealed interface StorageEvent {
    public data class SetLimit(
        val limit: ReadingCacheLimit,
    ) : StorageEvent

    /** Empties the picture caches and the kept chapters. */
    public data object ClearReadingCache : StorageEvent

    /** Turns the background read of every page of the sources' lists on or off. */
    public data class SetBuildWholeCatalogue(
        val on: Boolean,
    ) : StorageEvent

    /** Empties the merged catalogue only. */
    public data object ClearCatalogue : StorageEvent

    /** Measures again. */
    public data object Refresh : StorageEvent

    public data class MessageShown(
        val id: Long,
    ) : StorageEvent
}
