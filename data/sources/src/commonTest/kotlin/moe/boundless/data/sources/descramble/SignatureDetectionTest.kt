package moe.boundless.data.sources.descramble

import kotlin.test.Test
import kotlin.test.assertEquals

/** The signature check of `_hasImageSignature` in lib/sources/image_descrambler.dart. */
class SignatureDetectionTest {
    private val jpeg = unsignedBytes(255, 216, 255, 224, 0, 16, 74, 70, 73, 70, 0, 1, 1, 2, 3, 4, 5, 6, 7, 8)
    private val png = unsignedBytes(137, 80, 78, 71, 13, 10, 26, 10, 0, 0, 0, 13, 9, 9, 9, 9, 9, 9)
    private val webp = unsignedBytes(82, 73, 70, 70, 1, 2, 3, 4, 87, 69, 66, 80, 9, 9, 9, 9)

    @Test
    fun `a JPEG PNG or WebP start is a signature`() {
        assertEquals(true, hasImageSignature(jpeg))
        assertEquals(true, hasImageSignature(png))
        assertEquals(true, hasImageSignature(webp))
    }

    @Test
    fun `twelve bytes are enough and eleven are not`() {
        assertEquals(true, hasImageSignature(jpeg.copyOf(12)))
        assertEquals(false, hasImageSignature(jpeg.copyOf(11)))
        assertEquals(false, hasImageSignature(png.copyOf(11)))
        assertEquals(false, hasImageSignature(ByteArray(0)))
    }

    @Test
    fun `a JPEG needs only its first two bytes`() {
        val changed = jpeg.copyOf()
        changed[2] = 0
        assertEquals(true, hasImageSignature(changed))
        changed[1] = 0
        assertEquals(false, hasImageSignature(changed))
    }

    @Test
    fun `a PNG needs its first four bytes`() {
        for (position in 0 until 4) {
            val changed = png.copyOf()
            changed[position] = 0
            assertEquals(false, hasImageSignature(changed), "byte $position")
        }
        val tail = png.copyOf()
        tail[4] = 0
        assertEquals(true, hasImageSignature(tail))
    }

    @Test
    fun `a WebP needs RIFF at the start and WEBP at byte 8`() {
        for (position in listOf(0, 1, 2, 3, 8, 9, 10, 11)) {
            val changed = webp.copyOf()
            changed[position] = 0
            assertEquals(false, hasImageSignature(changed), "byte $position")
        }
        val size = webp.copyOf()
        size[4] = 0
        size[7] = 0
        assertEquals(true, hasImageSignature(size))
    }

    @Test
    fun `zeros and text are not images`() {
        assertEquals(false, hasImageSignature(ByteArray(12)))
        assertEquals(false, hasImageSignature("<html><body></body></html>".encodeToByteArray()))
    }

    @Test
    fun `bytes above 127 compare as unsigned values`() {
        val almost = jpeg.copyOf()
        almost[0] = 0x7F
        assertEquals(false, hasImageSignature(almost))
    }
}
