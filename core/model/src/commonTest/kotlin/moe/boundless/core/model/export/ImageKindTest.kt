package moe.boundless.core.model.export

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImageKindTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private fun padded(
        text: String,
        at: Int = 0,
    ) = ByteArray(16).also { out -> text.forEachIndexed { i, c -> out[at + i] = c.code.toByte() } }

    @Test
    fun `the first bytes decide the type`() {
        assertEquals(ImageKind.Jpeg, ImageKind.of(bytes(0xFF, 0xD8, 0xFF, 0xE0)))
        assertEquals(ImageKind.Png, ImageKind.of(bytes(0x89, 'P'.code, 'N'.code, 'G'.code, 0x0D, 0x0A, 0x1A, 0x0A)))
        assertEquals(ImageKind.Gif, ImageKind.of(padded("GIF89a")))
        assertEquals(ImageKind.Webp, ImageKind.of(padded("RIFF").also { "WEBP".forEachIndexed { i, c -> it[8 + i] = c.code.toByte() } }))
        assertEquals(ImageKind.Bmp, ImageKind.of(padded("BM")))
        assertEquals(ImageKind.Avif, ImageKind.of(padded("ftypavif", at = 4)))
        assertEquals(ImageKind.Unknown, ImageKind.of(ByteArray(16)))
        assertEquals(ImageKind.Unknown, ImageKind.of(ByteArray(0)))
    }

    @Test
    fun `only jpeg png and gif go into an epub as they are`() {
        assertTrue(ImageKind.Jpeg.isEpubSafe && ImageKind.Png.isEpubSafe && ImageKind.Gif.isEpubSafe)
        assertFalse(ImageKind.Webp.isEpubSafe || ImageKind.Avif.isEpubSafe || ImageKind.Unknown.isEpubSafe)
        assertEquals("jpg", ImageKind.Unknown.extension)
    }
}
