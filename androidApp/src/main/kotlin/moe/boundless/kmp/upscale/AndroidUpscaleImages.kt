package moe.boundless.kmp.upscale

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import moe.boundless.core.images.ImageRef
import moe.boundless.data.upscale.OpenedSource
import moe.boundless.data.upscale.SourceHeader
import moe.boundless.data.upscale.UpscaleImages
import moe.boundless.kmp.translation.PageFiles
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/**
 * The picture side of upscaling on Android. The original comes from the same stack the reader and the covers use (the app's image disk
 * cache, fetched into it when it is not there yet), and is read with [BitmapFactory]. A result is encoded with [Bitmap.compress].
 */
internal class AndroidUpscaleImages(
    private val files: PageFiles,
    private val textureLimit: () -> Int,
) : UpscaleImages {
    override val maxTextureSide: Int get() = textureLimit()

    override suspend fun <T> withSource(
        ref: ImageRef,
        block: suspend (OpenedSource) -> T,
    ): T? =
        try {
            files.with(ref) { path -> block(FileSource(path)) }
        } catch (
            @Suppress("TooGenericExceptionCaught") unreachable: Exception,
        ) {
            if (unreachable is kotlinx.coroutines.CancellationException) throw unreachable
            null
        }

    override fun encodeJpeg(
        rgba: ByteArray,
        width: Int,
        height: Int,
        quality: Int,
    ): ByteArray? {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return try {
            bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(rgba))
            ByteArrayOutputStream(rgba.size / COMPRESSION_GUESS).use { out ->
                if (bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)) out.toByteArray() else null
            }
        } finally {
            bitmap.recycle()
        }
    }

    private class FileSource(
        private val path: String,
    ) : OpenedSource {
        override val header: SourceHeader? by lazy {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, options)
            if (options.outWidth > 0 &&
                options.outHeight > 0
            ) {
                SourceHeader(options.outWidth, options.outHeight, frames = framesOf())
            } else {
                null
            }
        }

        // An animated GIF or WebP is told from a still one by the container, because BitmapFactory decodes only the first frame.
        private fun framesOf(): Int {
            val head = ByteArray(HEADER_BYTES)
            val read =
                java.io
                    .File(path)
                    .inputStream()
                    .use { it.read(head) }
            if (read < MIN_HEADER) return 1
            val gif = head[0] == 'G'.code.toByte() && head[1] == 'I'.code.toByte() && head[2] == 'F'.code.toByte()
            if (gif) return if (isAnimatedGif(path)) 2 else 1
            val webp = String(head, 0, 4, Charsets.ISO_8859_1) == "RIFF" && String(head, 8, 4, Charsets.ISO_8859_1) == "WEBP"
            if (webp) {
                return if (String(head, 12, 4, Charsets.ISO_8859_1) == "VP8X" &&
                    (head[WEBP_FLAGS].toInt() and ANIMATION_FLAG) != 0
                ) {
                    2
                } else {
                    1
                }
            }
            return 1
        }

        override fun decode(): ByteArray? {
            val options =
                BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    if (Build.VERSION.SDK_INT >=
                        Build.VERSION_CODES.O
                    ) {
                        inPreferredColorSpace =
                            android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB)
                    }
                }
            val bitmap = BitmapFactory.decodeFile(path, options) ?: return null
            return try {
                // Straight (not premultiplied) pixels, which is what the tiling reads; an opaque picture is the same either way.
                val buffer = ByteBuffer.allocate(bitmap.width * bitmap.height * BYTES_PER_PIXEL)
                bitmap.copyPixelsToBuffer(buffer)
                buffer.array()
            } finally {
                bitmap.recycle()
            }
        }
    }

    private companion object {
        const val HEADER_BYTES = 32
        const val MIN_HEADER = 20
        const val ANIMATION_FLAG = 0x02
        const val WEBP_FLAGS = 20
        const val BYTES_PER_PIXEL = 4
        const val COMPRESSION_GUESS = 4

        /** A GIF with more than one image descriptor (0x2C) after its header is animated; one frame is a still. */
        fun isAnimatedGif(path: String): Boolean {
            val bytes = java.io.File(path).readBytes()
            var frames = 0
            for (i in bytes.indices) {
                // Graphic control extension: 0x21 0xF9 0x04, one per frame of an animation (and often one for a still with transparency).
                if (bytes[i] == 0x21.toByte() && i + 2 < bytes.size && bytes[i + 1] == 0xF9.toByte() &&
                    bytes[i + 2] == 0x04.toByte()
                ) {
                    frames++
                }
                if (frames > 1) return true
            }
            return false
        }
    }
}
