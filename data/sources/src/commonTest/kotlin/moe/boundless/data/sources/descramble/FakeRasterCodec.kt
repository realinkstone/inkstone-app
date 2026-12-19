package moe.boundless.data.sources.descramble

/**
 * A [RasterCodec] that stores a raster as plain bytes (a marker, the size, then every pixel), so a trip through it loses
 * nothing and a test sees exact pixels. Bytes that do not carry the marker are not an image. [encodeJpeg] writes the same
 * format and records the quality it was asked for.
 */
internal class FakeRasterCodec : RasterCodec {
    val decodedBytes = mutableListOf<ByteArray>()
    val qualities = mutableListOf<Int>()

    /** Called after every decode, before it returns. */
    var afterDecode: () -> Unit = {}

    /** When set, [encodeJpeg] reports that the platform could not encode. */
    var failEncode = false

    override fun decode(bytes: ByteArray): Raster? {
        decodedBytes += bytes
        afterDecode()
        if (bytes.size < HEADER_SIZE || !MARKER.indices.all { bytes[it] == MARKER[it] }) return null
        val width = intAt(bytes, MARKER.size)
        val height = intAt(bytes, MARKER.size + INT_SIZE)
        if (bytes.size != HEADER_SIZE + width * height * INT_SIZE) return null
        return Raster(width, height, IntArray(width * height) { intAt(bytes, HEADER_SIZE + it * INT_SIZE) })
    }

    override fun encodeJpeg(
        raster: Raster,
        quality: Int,
    ): ByteArray? {
        qualities += quality
        return if (failEncode) null else encode(raster)
    }

    /** The bytes this codec decodes back into [raster]. */
    fun encode(raster: Raster): ByteArray {
        val out = ByteArray(HEADER_SIZE + raster.pixels.size * INT_SIZE)
        MARKER.copyInto(out)
        putInt(out, MARKER.size, raster.width)
        putInt(out, MARKER.size + INT_SIZE, raster.height)
        raster.pixels.forEachIndexed { index, pixel -> putInt(out, HEADER_SIZE + index * INT_SIZE, pixel) }
        return out
    }

    private fun intAt(
        bytes: ByteArray,
        offset: Int,
    ): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or (bytes[offset + 3].toInt() and 0xFF)

    private fun putInt(
        bytes: ByteArray,
        offset: Int,
        value: Int,
    ) {
        bytes[offset] = (value ushr 24).toByte()
        bytes[offset + 1] = (value ushr 16).toByte()
        bytes[offset + 2] = (value ushr 8).toByte()
        bytes[offset + 3] = value.toByte()
    }

    private companion object {
        val MARKER = byteArrayOf(0x46, 0x41, 0x4B, 0x45)
        const val INT_SIZE = 4
        const val HEADER_SIZE = 12
    }
}
