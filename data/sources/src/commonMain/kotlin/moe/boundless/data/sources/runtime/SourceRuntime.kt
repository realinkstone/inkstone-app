package moe.boundless.data.sources.runtime

import moe.boundless.core.common.Outcome

/**
 * Owns one loaded engine per installed source, so switching tabs reuses a source's runtime instead of evaluating its
 * JavaScript again. Engines load lazily on first use, and the least recently used idle ones are closed once more than a
 * handful are loaded, because every engine holds the libraries and a heap.
 */
public interface SourceRuntime {
    /**
     * The client for an installed source, loading its engine if needed. Concurrent callers share one load. A failed load
     * is not remembered, so the next call tries again. [moe.boundless.core.common.AppError.NotFound] when the source is
     * not installed.
     */
    public suspend fun clientFor(sourceId: String): Outcome<SourceClient>

    /** Whether the source's engine is loaded or loading, so a fan-out can prefer sources that cost no new runtime. */
    public fun isLoaded(sourceId: String): Boolean

    /** Drops the engine after new code or a changed setting. Calls already running finish on the old one. */
    public suspend fun invalidate(sourceId: String)

    /** Closes the loaded engines no call is using, after the system asks for memory back. Each one loads again on its next call. */
    public suspend fun trimMemory() {}
}
