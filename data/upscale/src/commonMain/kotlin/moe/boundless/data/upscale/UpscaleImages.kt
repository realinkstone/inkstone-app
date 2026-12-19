package moe.boundless.data.upscale

import moe.boundless.core.images.ImageRef

/**
 * The picture side of upscaling, which only the platform can do: getting the original of an address onto the device, reading its
 * header and pixels, and writing a JPEG.
 */
public interface UpscaleImages {
    /** The largest side the GPU can hold as a texture, so a source that would double past it is skipped. */
    public val maxTextureSide: Int

    /**
     * Makes the original of [ref] available (from the page cache when it was shown, else fetched into it) and runs [block] with it open.
     * The source is only valid inside the block and is closed after it. Null when the original cannot be had.
     */
    public suspend fun <T> withSource(
        ref: ImageRef,
        block: suspend (OpenedSource) -> T,
    ): T?

    /** A JPEG of the straight RGBA picture, or null when the platform could not encode it. */
    public fun encodeJpeg(
        rgba: ByteArray,
        width: Int,
        height: Int,
        quality: Int,
    ): ByteArray?
}

/** One original picture, open for reading. */
public interface OpenedSource {
    /** The header, or null when this platform cannot decode the format. */
    public val header: SourceHeader?

    /** The pixels as straight RGBA, `width * height * 4` bytes, or null when decoding failed. */
    public fun decode(): ByteArray?
}

/** What the upscaler keeps across launches: the benchmark of the device and whether a GPU probe may have taken the app down. */
public interface UpscaleStateStore {
    public suspend fun benchmark(): UpscaleBenchmark?

    public suspend fun saveBenchmark(benchmark: UpscaleBenchmark)

    /** True when a GPU probe was started and never finished, so the GPU is ruled out on this device for good. */
    public suspend fun gpuProbeUnfinished(): Boolean

    public suspend fun setGpuProbeUnfinished(started: Boolean)
}
