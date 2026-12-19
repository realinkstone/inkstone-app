package moe.boundless.core.model.reader

import kotlin.math.max
import kotlin.math.min

/** How much a device is asked to hold. The platform picks it from the memory class and from low power mode. */
public enum class PerformanceTier {
    Light,
    Standard,
}

/** What the decoded pages of a reader may cost. A budget is a ceiling the platform image cache enforces. */
public data class ImageCacheBudget(
    /** The most decoded bytes the reader's page cache may hold. */
    val bytes: Long,
    /** The most decoded pictures, or null for no count limit. */
    val count: Int?,
)

/**
 * The reader's memory and network budgets per tier (the reader half of the Flutter `PerformanceBudgets`). Page sizes vary
 * wildly, so the byte budget is counted in screens: a 900 by 16000 strip page decodes to 55 MB, and one flat figure once let a
 * chapter hold 900 MB on a phone. Twelve screens of a 1080 by 2412 phone is about 125 MB.
 */
public data class ReaderBudgets(
    val cachedScreens: Int,
    val cachedScreensSharper: Int,
    val cacheCapBytes: Long,
    val cacheCapBytesSharper: Long,
    val sharperImageCount: Int,
    val cacheFloorBytes: Long,
    val cacheFloorBytesSharper: Long,
    /** Background page fetches at once. */
    val preloadInFlight: Int,
    /** The most pages Cache Ahead may fetch ahead whatever it says. */
    val cacheAheadCeiling: Int,
    /** How many pages ahead have their sizes read for page pairing. */
    val aspectPeekAhead: Int,
    /** The most one page may cost decoded before it is drawn in tiles instead (see [PageDecoding]). */
    val maxDirectPageBytes: Long,
) {
    /** The decoded page budget for a window of [widthPx] by [heightPx] pixels. [sharper] keeps more of them resident. */
    public fun imageCache(
        widthPx: Int,
        heightPx: Int,
        sharper: Boolean,
    ): ImageCacheBudget {
        val screenBytes = widthPx.toLong() * heightPx.toLong() * BYTES_PER_PIXEL
        val screens = if (sharper) cachedScreensSharper else cachedScreens
        val ceiling = if (sharper) cacheCapBytesSharper else cacheCapBytes
        val floor = if (sharper) cacheFloorBytesSharper else cacheFloorBytes
        return ImageCacheBudget(min(max(screenBytes * screens, floor), ceiling), if (sharper) sharperImageCount else null)
    }

    /** The tiers. */
    public companion object {
        private const val BYTES_PER_PIXEL = 4L
        private const val MB = 1L shl 20

        /**
         * The disk the reader's own picture cache may use until the Storage slice makes it a setting (the Flutter Reading Cache
         * limit, 1 GB by default, 100 MB to 10 GB or unrestricted when set). Decimal gigabytes, as the Flutter limit counts.
         * Sized so a 200 page chapter and its neighbours stay on disk: pages of 1 to 3 MB would not fit the 128 MB covers cache.
         */
        public const val READING_CACHE_DEFAULT_BYTES: Long = 1_000_000_000L

        /** The default tier. */
        public val Standard: ReaderBudgets =
            ReaderBudgets(
                cachedScreens = 12,
                cachedScreensSharper = 20,
                cacheCapBytes = 300 * MB,
                cacheCapBytesSharper = 600 * MB,
                sharperImageCount = 600,
                cacheFloorBytes = 0,
                cacheFloorBytesSharper = 0,
                preloadInFlight = 4,
                cacheAheadCeiling = Int.MAX_VALUE,
                aspectPeekAhead = 12,
                maxDirectPageBytes = 32 * MB,
            )

        /** For a phone short of memory, or in low power mode. */
        public val Light: ReaderBudgets =
            ReaderBudgets(
                cachedScreens = 7,
                cachedScreensSharper = 10,
                cacheCapBytes = 160 * MB,
                cacheCapBytesSharper = 300 * MB,
                sharperImageCount = 300,
                cacheFloorBytes = 64 * MB,
                cacheFloorBytesSharper = 96 * MB,
                preloadInFlight = 2,
                cacheAheadCeiling = 12,
                aspectPeekAhead = 6,
                maxDirectPageBytes = 20 * MB,
            )

        /** The budgets of [tier]. */
        public fun of(tier: PerformanceTier): ReaderBudgets = if (tier == PerformanceTier.Light) Light else Standard
    }
}
