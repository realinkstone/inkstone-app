package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.ReadingCacheLimit

/** The Reading Cache limit: how much disk the pictures a reader has seen may keep. It is device local. */
public interface ReadingCachePreferences {
    /** The limit now and after every change. */
    public val limit: Flow<ReadingCacheLimit>

    public suspend fun setLimit(limit: ReadingCacheLimit)

    /** The limit as it is now, for a cache that is being built and needs a size. */
    public suspend fun current(): ReadingCacheLimit
}
