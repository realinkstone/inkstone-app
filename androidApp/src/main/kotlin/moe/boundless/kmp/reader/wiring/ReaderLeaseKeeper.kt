package moe.boundless.kmp.reader.wiring

import coil3.ImageLoader
import moe.boundless.kmp.reader.platform.ReaderLoaderLease
import moe.boundless.kmp.reader.platform.ReaderLoaders
import moe.boundless.kmp.reader.platform.ReaderWindowSize

/**
 * One route's claim on the process wide [ReaderLoaders]. The loader is taken once the Sharper Pages setting is known, shared with
 * the page warmer through the holder, and given back when the route leaves, which empties the memory half of the reader's cache
 * when this was the last reader. A claim asked for after the release is refused, so a read of the setting that finishes late
 * cannot hold a loader nobody will close. Used on the main thread only.
 */
internal class ReaderLeaseKeeper(
    private val loaders: ReaderLoaders,
) {
    private var lease: ReaderLoaderLease? = null
    private var released = false

    /** The loader of this route's lease, taking the lease on the first call; null once the route has left. */
    fun acquire(
        window: ReaderWindowSize,
        sharper: Boolean,
    ): ImageLoader? {
        if (released) return null
        val held = lease ?: loaders.acquire(window, sharper).also { lease = it }
        return held.loader
    }

    /** Gives the lease back. Later calls to [acquire] return null. */
    fun release() {
        released = true
        lease?.close()
        lease = null
    }
}
