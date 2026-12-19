package moe.boundless.data.upscale

/** What an upscale is for: a cover, or a page of a long strip. A page waits for nothing but a cover waits for a page. */
public enum class UpscaleKind {
    Cover,
    Page,
}

/**
 * Why a source made no output. Kept by name in the cache's source index, so renaming a value forgets what it recorded.
 */
public enum class UpscaleSkip {
    /** Already at least as large as it is shown: nothing to gain. */
    LargeEnough,

    /** Doubling it would pass the GPU's texture limit or the memory budget. */
    TooLarge,

    /** A format this platform cannot decode. */
    Undecodable,

    /** An animated picture: an upscale would freeze it on one frame. */
    Animated,

    /** Real transparency, which the RGB only model would flatten. */
    Transparent,
}

/** The header of a picture, which answers every "skip it" question but one without decoding it. */
public data class SourceHeader(
    val width: Int,
    val height: Int,
    /** More than one means an animation. */
    val frames: Int = 1,
)

/** The rules of which source is worth upscaling. Pure, so a test pins them. */
public object UpscaleRules {
    /** Sources above this many pixels are skipped: the answer, the decoded input and the encoder's copies would need hundreds of MB. */
    public const val MAX_SOURCE_PIXELS: Int = 4_000_000

    /** The JPEG quality of a result. */
    public const val JPEG_QUALITY: Int = 90

    /**
     * Why [header] should not be upscaled for a picture shown [targetWidth] by [targetHeight] physical pixels, or null when it should. A
     * target of zero asks nothing of that side. [maxSide] is the largest side the GPU can hold as a texture.
     */
    public fun skipFor(
        header: SourceHeader,
        targetWidth: Int,
        targetHeight: Int,
        maxSide: Int,
    ): UpscaleSkip? =
        when {
            header.frames > 1 -> UpscaleSkip.Animated
            header.width >= targetWidth && header.height >= targetHeight -> UpscaleSkip.LargeEnough
            header.width * UpscaleTiling.SCALE > maxSide || header.height * UpscaleTiling.SCALE > maxSide -> UpscaleSkip.TooLarge
            header.width.toLong() * header.height > MAX_SOURCE_PIXELS -> UpscaleSkip.TooLarge
            else -> null
        }

    /** Whether any pixel of the straight RGBA picture is meaningfully transparent (alpha under 0.98). */
    public fun hasTransparency(rgba: ByteArray): Boolean {
        var i = 3
        while (i < rgba.size) {
            if ((rgba[i].toInt() and 0xFF) < OPAQUE_ALPHA) return true
            i += 4
        }
        return false
    }

    private const val OPAQUE_ALPHA = 250
}

/**
 * How fast this device runs one model tile, measured once and kept, and whether the work should run on the GPU. A strip page of 720 by
 * 1600 is 32 tiles; at 150 ms a tile that is about five seconds, which is the most a page can take before the reader has scrolled past it.
 */
public data class UpscaleBenchmark(
    /** The faster of the CPU and (when it was safe to try) the GPU. */
    val msPerTile: Int,
    /** True when the GPU was tried and beat the CPU. */
    val gpu: Boolean,
) {
    val fastEnoughForPages: Boolean get() = msPerTile <= MAX_MS_PER_TILE_FOR_PAGES

    /** What one typical strip page costs on this device. */
    val typicalPageMillis: Long get() = msPerTile.toLong() * TILES_PER_TYPICAL_PAGE

    public companion object {
        public const val TILES_PER_TYPICAL_PAGE: Int = 32
        public const val MAX_MS_PER_TILE_FOR_PAGES: Int = 150

        /**
         * The GPU is only tried on a device whose CPU already runs a tile at least this fast. A mobile GPU runs the model three to five
         * times faster than the same chip's CPU, so this keeps one GPU tile to a few hundred ms at worst; on a budget GPU a long
         * submission also stalls the display compositor, which has restarted a phone's whole UI.
         */
        public const val MAX_CPU_MS_FOR_GPU_PROBE: Int = 800
    }
}
