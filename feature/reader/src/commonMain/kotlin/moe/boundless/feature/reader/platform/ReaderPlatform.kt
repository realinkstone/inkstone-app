package moe.boundless.feature.reader.platform

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.core.model.reader.PerformanceTier

/**
 * Fetches one page picture into the platform's disk cache without showing it, for Cache Ahead and the next chapter lookahead. It
 * fetches the bytes and nothing more: no decode and no memory cache entry, so a warm never evicts a page that is on screen. The
 * implementation runs on the pipeline of the reader that is open (Coil on Android, the `ImagePipeline` actor on Apple), reached
 * through the process scoped holder the reader's route acquires when it opens and releases when it closes (design 6.3), so the
 * page lands in the reader's own `reader_pages` cache and reaching it is a disk hit. With no reader open it does nothing and
 * answers success, and it never builds a loader or a pipeline of its own. The picture's bytes never pass through Kotlin (ADR 0008,
 * 0011). A failure is the result, never a throw: a warm that fails is the same as one that never ran.
 *
 * A scrambled page is not warmed ([moe.boundless.feature.reader.rules.PageWindow.canWarm]): its path writes nothing to the disk
 * cache (ADR 0016), so a warm would be a download for nothing.
 */
public interface PageWarmer {
    /** Fetches [ref] for a view about [targetWidthPx] pixels wide. */
    public suspend fun warm(
        ref: ImageRef,
        targetWidthPx: Int,
    ): Outcome<Unit>
}

/** The kind of connection the device has now and when it changes. Android reads the connectivity manager, Apple an `NWPathMonitor`. */
public interface NetworkClassSource {
    /** The last class seen. Unknown before the first read, which every gate allows. */
    public val current: NetworkClass

    /** Emits whenever the class changes. */
    public val changes: Flow<NetworkClass>

    /** Reads the connection now, updates [current] and returns it. A failing read leaves the class unknown. */
    public suspend fun refresh(): NetworkClass
}

/** Whether a device can upscale the pages of a long strip while they are read. */
public enum class PageUpscaling {
    /** No model here, the device is too slow to keep up with reading, or the engine failed. */
    Unavailable,

    /** The first measurement is running: the setting is shown, switched off, with a note. */
    Checking,

    /** A page takes about as long as reading it. */
    Ready,
}

/** The changes of [ReaderDevice.pageUpscaling], as an object of its own because a Swift device cannot implement a flow. */
public interface PageUpscalingFeed {
    public val changes: Flow<PageUpscaling>
}

/** What the device can tell the reader about itself that decides its budgets. */
public interface ReaderDevice {
    /** Light on a phone short of memory or in low power mode, Standard otherwise. */
    public val tier: PerformanceTier

    /** True on a tablet or Mac window: the dock card is narrower, the strip centres in landscape, spreads pair by default. */
    public val isLargeWindow: Boolean

    /** True where e-ink hardware can exist (Android). */
    public val supportsEink: Boolean

    /** True on iPadOS and macOS, where an orientation lock means nothing. */
    public val rotationLockIgnored: Boolean

    /**
     * True where the app can take the volume keys from the system while a reader is in front: Android only, as in the Flutter app
     * (`volumeKeys` is `androidOnly`). iOS has no public way to capture them, an observer of the output volume would leave the
     * system volume and its HUD changing and fire nothing at the ends of the range, so the two volume key rows are not offered
     * where this is false. Defaults to false.
     */
    public val supportsVolumeKeys: Boolean get() = false

    /** True where a scrolling reader can show the controls on an upward scroll and hide them on a downward one: Android for now. */
    public val supportsScrollReveal: Boolean get() = false

    /** True where full screen pages can be kept out of the camera cutout (Show Content in Cutout): Android, through its cutout mode. */
    public val supportsCutoutChoice: Boolean get() = false

    /** True where a paged reader can bend a page as it turns: every Apple device, and Android 13 or later (the AGSL shader). */
    public val supportsPageCurl: Boolean get() = false

    /** The longest side in pixels one picture may have to be drawn as a single texture; pages past it are tiled. */
    public val maxTextureSide: Int get() = DEFAULT_MAX_TEXTURE_SIDE

    /** True on the Mac, where a mouse drags a text selection, so novel text is selectable without Show Actions On Long Tap. */
    public val selectsWithPointer: Boolean get() = false

    /** True in the Windows and Mac window, whose reader draws no row for some of the phone settings. */
    public val isDesktop: Boolean get() = false

    /** AI upscaling of strip pages on this device: not offered, still being measured, or ready to be switched on. */
    public val pageUpscaling: PageUpscaling get() = PageUpscaling.Unavailable

    /** Tells when [pageUpscaling] changes, so the setting appears when the measurement ends. Null where it never does. */
    public val pageUpscalingFeed: PageUpscalingFeed? get() = null

    /** Measures the device for page upscaling if that has not been done, so [pageUpscaling] settles. A call that finds it settled does nothing. */
    public fun checkPageUpscaling() {}

    /** The values of [maxTextureSide] a platform that cannot ask the GPU uses. */
    public companion object {
        /** Android's floor for a hardware bitmap, which older GPUs enforce. */
        public const val DEFAULT_MAX_TEXTURE_SIDE: Int = 4096
    }
}
