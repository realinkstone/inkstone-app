package moe.boundless.kmp.ui.images

import kotlin.math.min

/** The sizes of the two image caches (ADR 0011). */
internal object ImageCacheBudget {
    /** The decoded pictures in memory take this share of the app's memory class. */
    const val MEMORY_FRACTION: Double = 0.15

    /** The most the decoded pictures ever take, however much memory the device has. */
    const val MEMORY_CAP_BYTES: Long = 96L * 1024 * 1024

    /** The downloaded pictures on disk, evicted least recently used first. */
    const val DISK_BYTES: Long = 128L * 1024 * 1024

    /** The memory class to assume when the system does not say, a modest phone. */
    const val FALLBACK_MEMORY_CLASS_MB: Int = 128

    /** The directory under the cache directory that holds the disk cache. */
    const val DISK_DIRECTORY: String = "images"

    /** The memory cache size for a device whose app memory class is [memoryClassMb] megabytes. */
    fun memoryBytes(memoryClassMb: Int): Long {
        val share = (memoryClassMb.coerceAtLeast(0) * BYTES_PER_MB * MEMORY_FRACTION).toLong()
        return min(share, MEMORY_CAP_BYTES)
    }

    private const val BYTES_PER_MB = 1024L * 1024
}
