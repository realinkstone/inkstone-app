package moe.boundless.data.sources.descramble

/** The most pixels a codec decodes, far above the tallest page strip, so a hostile image cannot ask for gigabytes. */
internal const val MAX_RASTER_PIXELS = 50_000_000L

/** Whether a [width] by [height] picture is a size a [Raster] may hold. */
internal fun fitsRaster(
    width: Int,
    height: Int,
): Boolean = width > 0 && height > 0 && width.toLong() * height <= MAX_RASTER_PIXELS

/** A decoded picture: [pixels] hold `0xAARRGGBB` row by row from the top left corner, so [pixels] has `width * height` entries. */
internal class Raster(
    val width: Int,
    val height: Int,
    val pixels: IntArray,
)

/**
 * What each platform supplies: its own decoder and JPEG encoder, so the tile logic stays in common code. Neither call
 * throws. They are blocking, so the caller runs them off the main thread.
 */
internal interface RasterCodec {
    /** The picture in [bytes], or null when they are not an image this platform decodes or it is above [MAX_RASTER_PIXELS]. */
    fun decode(bytes: ByteArray): Raster?

    /** [raster] as JPEG at [quality] percent, the alpha channel ignored, or null when the platform could not encode it. */
    fun encodeJpeg(
        raster: Raster,
        quality: Int,
    ): ByteArray?
}
