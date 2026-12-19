package moe.boundless.kmp.reader.platform

import coil3.ImageLoader
import moe.boundless.core.model.reader.PerformanceTier
import moe.boundless.core.model.reader.ReaderBudgets
import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean

/** Makes the loader of the first lease. A test hands one that builds a fake. */
internal fun interface ReaderLoaderFactory {
    /** A new loader with the caches [spec] describes. */
    fun create(spec: ReaderCacheSpec): ImageLoader
}

/**
 * One reader's claim on the process wide loader. Closing it more than once releases once. [loader] is what the route provides as
 * `LocalReaderImageLoader`.
 */
internal class ReaderLoaderLease internal constructor(
    val loader: ImageLoader,
    private val onClose: () -> Unit,
) : Closeable {
    private val closed = AtomicBoolean(false)

    override fun close() {
        if (closed.compareAndSet(false, true)) onClose()
    }
}

/**
 * The process scoped holder that connects a reader's route to the page warmer (design 6.3, ADR 0016). The first lease builds the
 * loader with the budget of its window, a lease from a second window of the same process shares it so memory stays at one budget,
 * and the last close empties its memory cache, shuts it down and forgets it, which returns the process to its idle level. The disk
 * half stays, so a chapter read before is served without the network.
 */
internal class ReaderLoaders(
    private val tier: () -> PerformanceTier,
    /** The most the disk half may keep: the Reading Cache limit of Storage. Asked once per loader that is built. */
    private val diskBytes: () -> Long = { ReaderBudgets.READING_CACHE_DEFAULT_BYTES },
    private val factory: ReaderLoaderFactory,
) {
    private class Shared(
        val loader: ImageLoader,
    ) {
        var leases = 0
    }

    private val lock = Any()
    private var shared: Shared? = null

    /** The loader of the readers that are open, or null. The warmer reads it on every call and never builds one. */
    val current: ImageLoader? get() = synchronized(lock) { shared?.loader }

    /** Takes a lease for a reader in [window]. A later [sharper] or window does not rebuild a loader that is already open. */
    fun acquire(
        window: ReaderWindowSize,
        sharper: Boolean,
    ): ReaderLoaderLease =
        synchronized(lock) {
            val held = shared ?: Shared(factory.create(ReaderCacheSpec.of(window, sharper, tier(), diskBytes()))).also { shared = it }
            held.leases++
            ReaderLoaderLease(held.loader) { release(held) }
        }

    private fun release(held: Shared) {
        val last =
            synchronized(lock) {
                held.leases--
                (held.leases == 0 && shared === held).also { if (it) shared = null }
            }
        if (last) {
            held.loader.memoryCache?.clear()
            held.loader.shutdown()
        }
    }
}
