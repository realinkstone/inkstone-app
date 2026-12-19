package moe.boundless.desktop.ui.details

import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/**
 * Turns a picture the reader picked into a cover file: decoded with the codecs the app draws with (JPEG, PNG, WebP), turned upright by
 * its EXIF origin, no wider than 1200 px and kept as a JPEG at quality 90 (the same the Android and Apple apps make). The cover is only
 * ever drawn at poster size, so a full photo would be megabytes for nothing. A picture with transparency is laid on white.
 */
internal object CoverPicture {
    const val MAX_WIDTH: Int = 1200
    const val QUALITY: Int = 90

    /** The extensions the file dialog offers first. */
    val EXTENSIONS: List<String> = listOf("jpg", "jpeg", "png", "webp")

    /** The largest picture file read, and the most pixels one may hold: past these it is refused before it is decoded. */
    const val MAX_BYTES: Long = 40L * 1024 * 1024
    const val MAX_PIXELS: Long = 50_000_000L

    private const val WHITE = 0xFFFFFFFF.toInt()

    /** The size [width] by [height] scaled down to be [max] wide, or unchanged when it is not wider than that. */
    fun fit(
        width: Int,
        height: Int,
        max: Int = MAX_WIDTH,
    ): Pair<Int, Int> =
        if (width <= max) {
            width to height
        } else {
            max to (height.toLong() * max / width).toInt().coerceAtLeast(1)
        }

    /** The folder the prepared files wait in until the covers store moves them. */
    fun folder(): Path = Path.of(System.getProperty("java.io.tmpdir"), "boundless-cover-pick")

    /** The bytes of [file], or null when it is missing, empty, too big or unreadable. Blocking. */
    fun read(file: Path): ByteArray? =
        try {
            if (!Files.isRegularFile(file) || Files.size(file) !in 1..MAX_BYTES) null else Files.readAllBytes(file)
        } catch (e: IOException) {
            null
        } catch (e: SecurityException) {
            null
        }

    /** The path of the JPEG made from the picture in [bytes], written into [folder], or null when it is no picture. Blocking. */
    fun prepare(
        bytes: ByteArray,
        folder: Path = folder(),
    ): String? {
        val jpeg = encode(bytes) ?: return null
        return try {
            Files.createDirectories(folder)
            val file = Files.createTempFile(folder, "cover-", ".jpg")
            Files.write(file, jpeg)
            file.toString()
        } catch (e: IOException) {
            null
        }
    }

    /** The JPEG of the picture in [bytes], upright and at most [MAX_WIDTH] wide, or null when the bytes are no picture. */
    fun encode(bytes: ByteArray): ByteArray? =
        try {
            render(bytes)
        } catch (e: IllegalArgumentException) {
            null
        } catch (e: IllegalStateException) {
            null
        } catch (e: OutOfMemoryError) {
            null
        }

    // Skia turns a picture upright by its EXIF origin when it decodes it (a quarter turn photo comes out as tall as it is shown), so the
    // size read here is the upright one and nothing is turned a second time.
    private fun render(bytes: ByteArray): ByteArray? {
        Image.makeFromEncoded(bytes).use { image ->
            val width = image.width
            val height = image.height
            if (width <= 0 || height <= 0 || width.toLong() * height > MAX_PIXELS) return null
            val (target, targetHeight) = fit(width, height)
            Surface.makeRasterN32Premul(target, targetHeight).use { surface ->
                surface.canvas.clear(WHITE)
                val from = Rect.makeWH(width.toFloat(), height.toFloat())
                val to = Rect.makeWH(target.toFloat(), targetHeight.toFloat())
                surface.canvas.drawImageRect(image, from, to, FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true)
                surface.makeImageSnapshot().use { snapshot ->
                    return snapshot.encodeToData(EncodedImageFormat.JPEG, QUALITY)?.use { it.bytes }
                }
            }
        }
    }
}
