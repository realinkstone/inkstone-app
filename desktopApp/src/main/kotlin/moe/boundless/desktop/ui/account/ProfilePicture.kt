package moe.boundless.desktop.ui.account

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.boundless.data.account.ProfileImageKind
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

/** A finished picture ready to send: [bytes] of type [mime]. */
internal class PreparedPicture(
    val bytes: ByteArray,
    val mime: String,
)

/**
 * Makes the picture a reader chose into what the site stores: a square 512 pixel JPEG for the profile picture, a wide 1600 by 600
 * JPEG for the background, both cropped from the middle and squeezed under the site's size limit. A GIF is sent as it is, because
 * drawing it would lose the animation; the site refuses it for an account that may not have one.
 */
internal object ProfilePicture {
    private const val AVATAR_SIDE = 512
    private const val BANNER_WIDTH = 1600
    private const val BANNER_HEIGHT = 600
    private const val AVATAR_LIMIT = 900_000
    private const val BANNER_LIMIT = 1_800_000
    private const val GIF_LIMIT = 19_000_000
    private const val START_QUALITY = 0.9f
    private const val LOWEST_QUALITY = 0.4f
    private const val QUALITY_STEP = 0.1f
    private val GIF_HEADER = "GIF8".encodeToByteArray()

    suspend fun prepare(
        file: Path,
        kind: ProfileImageKind,
    ): PreparedPicture? =
        withContext(Dispatchers.IO) {
            runCatching {
                val raw = Files.readAllBytes(file)
                if (raw.size >= GIF_HEADER.size && raw.copyOf(GIF_HEADER.size).contentEquals(GIF_HEADER)) {
                    return@runCatching if (raw.size <= GIF_LIMIT) PreparedPicture(raw, "image/gif") else null
                }
                val (width, height, limit) =
                    if (kind == ProfileImageKind.Avatar) {
                        Triple(AVATAR_SIDE, AVATAR_SIDE, AVATAR_LIMIT)
                    } else {
                        Triple(BANNER_WIDTH, BANNER_HEIGHT, BANNER_LIMIT)
                    }
                val source = ImageIO.read(ByteArrayInputStream(raw)) ?: return@runCatching null
                val cropped = crop(source, width, height)
                var quality = START_QUALITY
                var out: ByteArray
                do {
                    out = jpeg(cropped, quality)
                    quality -= QUALITY_STEP
                } while (out.size > limit && quality >= LOWEST_QUALITY - 0.001f)
                if (out.size <= limit) PreparedPicture(out, "image/jpeg") else null
            }.getOrNull()
        }

    // The middle of [source] with the shape of the target, scaled to the target's size (never enlarged past the source), on white
    // so a picture with see through parts does not turn black in a JPEG.
    private fun crop(
        source: BufferedImage,
        targetWidth: Int,
        targetHeight: Int,
    ): BufferedImage {
        val wanted = targetWidth.toFloat() / targetHeight
        val have = source.width.toFloat() / source.height
        val cropWidth = if (have > wanted) (source.height * wanted).toInt() else source.width
        val cropHeight = if (have > wanted) source.height else (source.width / wanted).toInt()
        val left = (source.width - cropWidth) / 2
        val top = (source.height - cropHeight) / 2
        val scale = minOf(1f, targetWidth.toFloat() / cropWidth)
        val outWidth = (cropWidth * scale).toInt().coerceAtLeast(1)
        val outHeight = (cropHeight * scale).toInt().coerceAtLeast(1)
        val out = BufferedImage(outWidth, outHeight, BufferedImage.TYPE_INT_RGB)
        val g = out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.color = java.awt.Color.WHITE
        g.fillRect(0, 0, outWidth, outHeight)
        g.drawImage(source, 0, 0, outWidth, outHeight, left, top, left + cropWidth, top + cropHeight, null)
        g.dispose()
        return out
    }

    private fun jpeg(
        image: BufferedImage,
        quality: Float,
    ): ByteArray {
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        val params =
            writer.defaultWriteParam.apply {
                compressionMode = ImageWriteParam.MODE_EXPLICIT
                compressionQuality = quality
            }
        val bytes = ByteArrayOutputStream()
        ImageIO.createImageOutputStream(bytes).use { stream ->
            writer.output = stream
            writer.write(null, IIOImage(image, null, null), params)
        }
        writer.dispose()
        return bytes.toByteArray()
    }
}
