package moe.boundless.data.local.format

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FormatDetectionTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private fun detect(
        head: ByteArray,
        name: String = "file.bin",
    ) = FormatDetection.detect(head, name)

    @Test
    fun `a zip is a zip by its signature whatever it is called`() {
        assertEquals(DetectedFormat.Zip, detect(bytes(0x50, 0x4B, 0x03, 0x04), "book.pdf"))
        assertEquals(DetectedFormat.Zip, detect(bytes(0x50, 0x4B, 0x05, 0x06)))
        assertEquals(DetectedFormat.Zip, detect(bytes(0x50, 0x4B, 0x07, 0x08)))
    }

    @Test
    fun `PK followed by anything else is not a zip`() {
        assertEquals(DetectedFormat.Unknown, detect(bytes(0x50, 0x4B, 0x09, 0x00)))
    }

    @Test
    fun `a pdf a rar and the images are told by their magic bytes`() {
        assertEquals(DetectedFormat.Pdf, detect("%PDF-1.7".encodeToByteArray()))
        assertEquals(DetectedFormat.Rar, detect(bytes(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x00)))
        assertEquals(DetectedFormat.Rar, detect(bytes(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00)))
        assertEquals(DetectedFormat.Image, detect(bytes(0xFF, 0xD8, 0xFF, 0xE0)))
        assertEquals(DetectedFormat.Image, detect(bytes(0x89, 0x50, 0x4E, 0x47)))
        assertEquals(DetectedFormat.Image, detect("GIF89a....".encodeToByteArray()))
        assertEquals(DetectedFormat.Image, detect("RIFF....WEBPVP8 ".encodeToByteArray()))
    }

    @Test
    fun `a RIFF file that is not a WEBP is not an image`() {
        assertEquals(DetectedFormat.Unknown, detect("RIFF....WAVEfmt ".encodeToByteArray()))
    }

    @Test
    fun `a mobi names itself at offset 60`() {
        val head = ByteArray(80)
        "BOOKMOBI".encodeToByteArray().copyInto(head, 60)
        assertEquals(DetectedFormat.Mobi, detect(head, "x.prc"))
    }

    @Test
    fun `text is told by its extension and by having no NUL byte`() {
        assertEquals(DetectedFormat.Text, detect("hello".encodeToByteArray(), "notes.TXT"))
        assertEquals(DetectedFormat.Text, detect("# hello".encodeToByteArray(), "notes.md"))
        assertEquals(DetectedFormat.Unknown, detect(bytes(65, 0, 66), "notes.txt"))
        assertEquals(DetectedFormat.Unknown, detect("hello".encodeToByteArray(), "notes.doc"))
    }

    @Test
    fun `a zip with a container xml is an epub and any other is a comic archive`() {
        assertEquals(ZipKind.Epub, FormatDetection.zipKind(listOf("mimetype", "META-INF/container.xml", "OEBPS/ch1.xhtml")))
        assertEquals(ZipKind.Cbz, FormatDetection.zipKind(listOf("001.jpg", "002.jpg")))
    }

    @Test
    fun `image extensions are matched ignoring case`() {
        assertTrue(FormatDetection.hasImageExtension("a/B.JPG"))
        assertTrue(FormatDetection.hasImageExtension("x.webp"))
        assertFalse(FormatDetection.hasImageExtension("ComicInfo.xml"))
        assertFalse(FormatDetection.hasImageExtension("body.txt"))
    }

    @Test
    fun `an entry name is safe unless it climbs or is absolute`() {
        assertTrue(isSafeEntryName("a/b/001.jpg"))
        assertFalse(isSafeEntryName("../evil.jpg"))
        assertFalse(isSafeEntryName("a/../../evil.jpg"))
        assertFalse(isSafeEntryName("/abs.jpg"))
        assertFalse(isSafeEntryName("\\abs.jpg"))
        assertFalse(isSafeEntryName("a\\..\\b.jpg"))
    }
}
