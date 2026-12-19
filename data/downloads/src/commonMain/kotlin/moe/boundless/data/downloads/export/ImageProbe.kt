package moe.boundless.data.downloads.export

import moe.boundless.core.model.export.ImageKind
import okio.FileHandle
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.use

/** A picture's size in pixels. */
internal data class ImageSize(
    val width: Int,
    val height: Int,
)

/** What the export reads of a saved page without decoding it: the type from its first bytes and the size from its header. */
internal class ImageProbe(
    private val fileSystem: FileSystem,
) {
    /** The type of the picture at [path]; [ImageKind.Unknown] when it cannot be read. */
    fun kindOf(path: Path): ImageKind =
        try {
            fileSystem.openReadOnly(path).use { handle -> ImageKind.of(handle.bytes(0, HEAD)) }
        } catch (_: IOException) {
            ImageKind.Unknown
        }

    /**
     * Whether the picture at [path] keeps every pixel it was made from: a PNG, GIF or bitmap always does, a WebP does when it is the
     * lossless kind (its first picture chunk is `VP8L`), a JPEG or an AVIF is taken to be lossy.
     */
    fun isLossless(
        path: Path,
        kind: ImageKind,
    ): Boolean =
        when (kind) {
            ImageKind.Png, ImageKind.Gif, ImageKind.Bmp -> true
            ImageKind.Webp -> webpIsLossless(path)
            else -> false
        }

    // Walks the RIFF chunks to the first picture chunk: VP8L is lossless, VP8 (with a trailing space) is lossy. An extended file
    // (VP8X) may carry an ALPH chunk first, which belongs to a lossy picture.
    private fun webpIsLossless(path: Path): Boolean =
        try {
            fileSystem.openReadOnly(path).use { handle ->
                var at = RIFF_HEADER.toLong()
                var result = false
                var steps = 0
                while (steps++ < WEBP_CHUNK_LIMIT) {
                    val head = handle.bytes(at, CHUNK_HEADER)
                    if (head.size < CHUNK_HEADER) break
                    val type = head.decodeToString(0, 4)
                    val length = littleEndian32(head, 4)
                    if (type == "VP8L") {
                        result = true
                        break
                    }
                    if (type == "VP8 ") break
                    if (length < 0) break
                    at += CHUNK_HEADER + length + (length and 1)
                }
                result
            }
        } catch (_: IOException) {
            false
        }

    private fun littleEndian32(
        b: ByteArray,
        offset: Int,
    ): Int =
        (b[offset].toInt() and 0xFF) or ((b[offset + 1].toInt() and 0xFF) shl 8) or
            ((b[offset + 2].toInt() and 0xFF) shl 16) or ((b[offset + 3].toInt() and 0xFF) shl 24)

    /** The size of a JPEG, PNG or GIF from its header, or null for another type or a header that does not say. */
    fun sizeOf(
        path: Path,
        kind: ImageKind,
    ): ImageSize? =
        try {
            fileSystem.openReadOnly(path).use { handle ->
                when (kind) {
                    ImageKind.Png -> pngSize(handle)
                    ImageKind.Gif -> gifSize(handle)
                    ImageKind.Jpeg -> jpegSize(handle)
                    else -> null
                }
            }
        } catch (_: IOException) {
            null
        }

    private fun pngSize(handle: FileHandle): ImageSize? {
        val b = handle.bytes(0, PNG_HEADER)
        if (b.size < PNG_HEADER || b[12].toInt() != 'I'.code || b[13].toInt() != 'H'.code || b[14].toInt() != 'D'.code ||
            b[15].toInt() != 'R'.code
        ) {
            return null
        }
        return valid(bigEndian(b, 16), bigEndian(b, 20))
    }

    private fun gifSize(handle: FileHandle): ImageSize? {
        val b = handle.bytes(0, GIF_HEADER)
        if (b.size < GIF_HEADER) return null
        return valid(littleEndian16(b, 6), littleEndian16(b, 8))
    }

    // Walks the segments, skipping each by its length, to the first start of frame.
    private fun jpegSize(handle: FileHandle): ImageSize? {
        var at = 2L
        while (true) {
            val head = handle.bytes(at, 2)
            if (head.size < 2 || head[0].toInt() and 0xFF != 0xFF) return null
            var marker = head[1].toInt() and 0xFF
            at += 2
            while (marker == 0xFF) {
                val next = handle.bytes(at, 1)
                if (next.isEmpty()) return null
                marker = next[0].toInt() and 0xFF
                at++
            }
            if (marker == 0xD9 || marker == 0xDA) return null
            if (marker == 0x01 || marker in 0xD0..0xD8) continue
            val lengthBytes = handle.bytes(at, 2)
            if (lengthBytes.size < 2) return null
            val length = ((lengthBytes[0].toInt() and 0xFF) shl 8) or (lengthBytes[1].toInt() and 0xFF)
            if (length < 2) return null
            val isFrame = marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC
            if (isFrame) {
                val d = handle.bytes(at + 2, 5)
                if (d.size < 5) return null
                val height = ((d[1].toInt() and 0xFF) shl 8) or (d[2].toInt() and 0xFF)
                val width = ((d[3].toInt() and 0xFF) shl 8) or (d[4].toInt() and 0xFF)
                return valid(width, height)
            }
            at += length
        }
    }

    private fun FileHandle.bytes(
        offset: Long,
        count: Int,
    ): ByteArray {
        val buffer = ByteArray(count)
        val read = read(offset, buffer, 0, count)
        return if (read <= 0) ByteArray(0) else buffer.copyOf(read)
    }

    private fun bigEndian(
        b: ByteArray,
        offset: Int,
    ): Int =
        ((b[offset].toInt() and 0xFF) shl 24) or ((b[offset + 1].toInt() and 0xFF) shl 16) or
            ((b[offset + 2].toInt() and 0xFF) shl 8) or (b[offset + 3].toInt() and 0xFF)

    private fun littleEndian16(
        b: ByteArray,
        offset: Int,
    ): Int = (b[offset].toInt() and 0xFF) or ((b[offset + 1].toInt() and 0xFF) shl 8)

    private fun valid(
        width: Int,
        height: Int,
    ): ImageSize? = if (width > 0 && height > 0) ImageSize(width, height) else null

    private companion object {
        const val HEAD = 16
        const val RIFF_HEADER = 12
        const val CHUNK_HEADER = 8
        const val WEBP_CHUNK_LIMIT = 16
        const val PNG_HEADER = 24
        const val GIF_HEADER = 10
    }
}
