package moe.boundless.desktop.ui.details

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import java.nio.file.Files
import kotlin.io.path.deleteRecursively
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The cover made from a picture the reader picked: its size, its turn, its colour and what is refused. */
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
class CoverPictureTest {
    private fun picture(
        width: Int,
        height: Int,
        format: EncodedImageFormat,
        color: Int = 0xFF3366CC.toInt(),
    ): ByteArray {
        val surface = Surface.makeRasterN32Premul(width, height)
        surface.canvas.clear(color)
        return checkNotNull(surface.makeImageSnapshot().encodeToData(format, 90)).bytes
    }

    private fun sizeOf(bytes: ByteArray): Pair<Int, Int> = Image.makeFromEncoded(bytes).use { it.width to it.height }

    // A JPEG with the EXIF block a camera writes, saying how the camera was held (6 is a quarter turn clockwise).
    private fun withOrientation(
        jpeg: ByteArray,
        orientation: Int,
    ): ByteArray {
        val tiff =
            byteArrayOf(0x4D, 0x4D, 0x00, 0x2A, 0x00, 0x00, 0x00, 0x08, 0x00, 0x01) +
                byteArrayOf(0x01, 0x12, 0x00, 0x03, 0x00, 0x00, 0x00, 0x01, 0x00, orientation.toByte(), 0x00, 0x00) +
                byteArrayOf(0x00, 0x00, 0x00, 0x00)
        val payload = "Exif".toByteArray() + byteArrayOf(0, 0) + tiff
        val length = payload.size + 2
        val segment = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (length shr 8).toByte(), length.toByte()) + payload
        return jpeg.copyOfRange(0, 2) + segment + jpeg.copyOfRange(2, jpeg.size)
    }

    @Test
    fun `a wide picture is scaled to 1200 and a narrow one is left alone`() {
        assertEquals(1200 to 600, CoverPicture.fit(2400, 1200))
        assertEquals(800 to 600, CoverPicture.fit(800, 600))
        assertEquals(1200 to 1, CoverPicture.fit(1201, 1), "a sliver keeps a pixel")
    }

    @Test
    fun `a PNG becomes a JPEG no wider than 1200`() {
        val jpeg = assertNotNull(CoverPicture.encode(picture(2400, 1200, EncodedImageFormat.PNG)))

        assertEquals(1200 to 600, sizeOf(jpeg))
        assertEquals(0xFF.toByte(), jpeg[0])
        assertEquals(0xD8.toByte(), jpeg[1], "the bytes start as a JPEG does")
        assertEquals(30 to 40, sizeOf(assertNotNull(CoverPicture.encode(picture(30, 40, EncodedImageFormat.PNG)))), "small stays small")
    }

    @Test
    fun `a WebP picture is taken as well`() {
        val jpeg = assertNotNull(CoverPicture.encode(picture(300, 450, EncodedImageFormat.WEBP)))

        assertEquals(300 to 450, sizeOf(jpeg))
    }

    @Test
    fun `transparency is laid on white`() {
        val jpeg = assertNotNull(CoverPicture.encode(picture(20, 20, EncodedImageFormat.PNG, color = 0)))

        val pixel = Bitmap.makeFromImage(Image.makeFromEncoded(jpeg)).getColor(10, 10)

        listOf(pixel shr 16 and 0xFF, pixel shr 8 and 0xFF, pixel and 0xFF).forEach { assertTrue(it >= 0xF0, "white, not black: $it") }
    }

    @Test
    fun `a quarter turn in the EXIF block stands the picture upright`() {
        val sideways = withOrientation(picture(40, 20, EncodedImageFormat.JPEG), 6)

        assertEquals(20 to 40, sizeOf(assertNotNull(CoverPicture.encode(sideways))))
        assertEquals(40 to 20, sizeOf(assertNotNull(CoverPicture.encode(withOrientation(picture(40, 20, EncodedImageFormat.JPEG), 1)))))
    }

    @Test
    fun `bytes that are no picture make no cover`() {
        assertNull(CoverPicture.encode(ByteArray(0)))
        assertNull(CoverPicture.encode("not a picture at all".toByteArray()))
        assertNull(CoverPicture.prepare("not a picture at all".toByteArray()))
    }

    @Test
    fun `prepare writes the JPEG into the folder and gives its path`() {
        val folder = Files.createTempDirectory("boundless-cover-test")
        try {
            val path = assertNotNull(CoverPicture.prepare(picture(64, 96, EncodedImageFormat.PNG), folder))

            assertTrue(path.endsWith(".jpg"))
            assertEquals(
                folder,
                java.nio.file.Path
                    .of(path)
                    .parent,
            )
            assertEquals(
                64 to 96,
                sizeOf(
                    Files.readAllBytes(
                        java.nio.file.Path
                            .of(path),
                    ),
                ),
            )
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun `a file is read when it holds something and is not too big`() {
        val folder = Files.createTempDirectory("boundless-cover-test")
        try {
            val empty = Files.createFile(folder.resolve("empty.png"))
            val real = Files.write(folder.resolve("real.png"), byteArrayOf(1, 2, 3))

            assertNull(CoverPicture.read(folder.resolve("missing.png")))
            assertNull(CoverPicture.read(empty))
            assertNull(CoverPicture.read(folder), "a folder is no picture")
            assertContentEquals(byteArrayOf(1, 2, 3), CoverPicture.read(real))
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun `the file dialog offers the three kinds`() {
        assertEquals(listOf("jpg", "jpeg", "png", "webp"), CoverPicture.EXTENSIONS)
    }
}
