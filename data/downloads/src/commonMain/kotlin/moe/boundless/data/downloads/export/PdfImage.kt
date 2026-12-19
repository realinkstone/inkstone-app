package moe.boundless.data.downloads.export

import moe.boundless.core.model.export.ImageKind

/** A page picture in the form a PDF holds it: the file's own compressed data, so nothing is decoded or re-encoded. */
internal class PdfImage(
    val width: Int,
    val height: Int,
    /** The PDF color space, as written in the image dictionary. */
    val colorSpace: String,
    val bitsPerComponent: Int,
    /** The PDF filter that reads [data]: `/DCTDecode` for a JPEG, `/FlateDecode` for the data of a PNG. */
    val filter: String,
    /** The `/DecodeParms` value of a PNG, which tells the Flate filter about the row filters the PNG used. */
    val decodeParms: String?,
    val data: ByteArray,
)

/**
 * Reads what a PDF needs to embed a JPEG or a PNG as it is, from the file's headers. A picture this cannot take whole (a PNG with
 * transparency of any kind or interlacing, a CMYK or arithmetic coded JPEG, any other type) is null, and the export has it re-encoded as an
 * opaque JPEG first.
 */
internal object PdfImages {
    fun of(
        bytes: ByteArray,
        kind: ImageKind,
    ): PdfImage? =
        when (kind) {
            ImageKind.Jpeg -> jpeg(bytes)
            ImageKind.Png -> png(bytes)
            else -> null
        }

    // Walks the segments to the first start of frame. Only 8 bit gray and color pictures are taken, in the baseline, extended and
    // progressive forms every viewer reads; Adobe CMYK, arithmetic coding and lossless are left for the re-encoder.
    fun jpeg(bytes: ByteArray): PdfImage? {
        var at = 2
        while (at + 3 < bytes.size) {
            if (bytes.u8(at) != 0xFF) return null
            var marker = bytes.u8(at + 1)
            at += 2
            while (marker == 0xFF && at < bytes.size) marker = bytes.u8(at++)
            if (marker == 0x01 || marker in 0xD0..0xD8) continue
            if (marker == 0xD9 || marker == 0xDA || at + 2 > bytes.size) return null
            val length = bytes.u16(at)
            if (length < 2) return null
            val isFrame = marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC
            if (isFrame) {
                if (marker != 0xC0 && marker != 0xC1 && marker != 0xC2) return null
                if (at + 8 > bytes.size || bytes.u8(at + 2) != 8) return null
                val height = bytes.u16(at + 3)
                val width = bytes.u16(at + 5)
                val space =
                    when (bytes.u8(at + 7)) {
                        1 -> "/DeviceGray"
                        3 -> "/DeviceRGB"
                        else -> return null
                    }
                if (width <= 0 || height <= 0) return null
                return PdfImage(width, height, space, 8, "/DCTDecode", null, bytes)
            }
            at += length
        }
        return null
    }

    // The data chunks of a non interlaced PNG without an alpha channel are already the zlib stream the Flate filter reads, row
    // filters included (predictor 15), so they go in as they are.
    fun png(bytes: ByteArray): PdfImage? {
        if (bytes.size < PNG_SIGNATURE_SIZE || !bytes.startsWithPngSignature()) return null
        var at = PNG_SIGNATURE_SIZE
        var width = 0
        var height = 0
        var depth = 0
        var colorType = -1
        var palette: ByteArray? = null
        val data = ArrayList<ByteArray>()
        var seenHeader = false
        var seeThrough = false
        while (at + 12 <= bytes.size) {
            val length = bytes.u32(at)
            val type = bytes.ascii(at + 4)
            val body = at + 8
            if (length < 0 || body.toLong() + length > bytes.size) return null
            when (type) {
                "IHDR" -> {
                    if (length < 13) return null
                    width = bytes.u32(body)
                    height = bytes.u32(body + 4)
                    depth = bytes.u8(body + 8)
                    colorType = bytes.u8(body + 9)
                    if (bytes.u8(body + 10) != 0 || bytes.u8(body + 11) != 0 || bytes.u8(body + 12) != 0) return null
                    seenHeader = true
                }

                "PLTE" -> {
                    palette = bytes.copyOfRange(body, body + length)
                }

                // A palette or colour key with transparent entries: the pixels are see-through though the picture has no alpha channel.
                "tRNS" -> {
                    seeThrough = true
                }

                "IDAT" -> {
                    data += bytes.copyOfRange(body, body + length)
                }

                "IEND" -> {
                    break
                }
            }
            at = body + length + 4
        }
        if (!seenHeader || width <= 0 || height <= 0 || data.isEmpty() || seeThrough) return null
        val (space, colors) =
            when (colorType) {
                0 -> if (depth in GRAY_DEPTHS) "/DeviceGray" to 1 else return null
                2 -> if (depth == 8 || depth == 16) "/DeviceRGB" to 3 else return null
                3 -> if (depth in PALETTE_DEPTHS) indexed(palette ?: return null) to 1 else return null
                else -> return null
            }
        val joined = ByteArray(data.sumOf { it.size })
        var offset = 0
        for (chunk in data) {
            chunk.copyInto(joined, offset)
            offset += chunk.size
        }
        val parms = "<< /Predictor 15 /Colors $colors /BitsPerComponent $depth /Columns $width >>"
        return PdfImage(width, height, space, depth, "/FlateDecode", parms, joined)
    }

    private fun indexed(palette: ByteArray): String {
        val entries = palette.size / 3
        if (entries == 0) return "/DeviceGray"
        val hex = StringBuilder(entries * 6)
        for (i in 0 until entries * 3) {
            val v = palette[i].toInt() and 0xFF
            hex.append(HEX[v shr 4]).append(HEX[v and 0xF])
        }
        return "[/Indexed /DeviceRGB ${entries - 1} <$hex>]"
    }

    private fun ByteArray.u8(index: Int): Int = this[index].toInt() and 0xFF

    private fun ByteArray.u16(index: Int): Int = (u8(index) shl 8) or u8(index + 1)

    // A length past what an Int holds is a corrupt file: it comes back negative and is refused.
    private fun ByteArray.u32(index: Int): Int = (u8(index) shl 24) or (u8(index + 1) shl 16) or (u8(index + 2) shl 8) or u8(index + 3)

    private fun ByteArray.ascii(index: Int): String = CharArray(4) { u8(index + it).toChar() }.concatToString()

    private fun ByteArray.startsWithPngSignature(): Boolean {
        val signature = intArrayOf(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        return signature.indices.all { u8(it) == signature[it] }
    }

    private const val PNG_SIGNATURE_SIZE = 8
    private val GRAY_DEPTHS = setOf(1, 2, 4, 8, 16)
    private val PALETTE_DEPTHS = setOf(1, 2, 4, 8)
    private const val HEX = "0123456789ABCDEF"
}
