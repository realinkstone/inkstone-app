package moe.boundless.data.sources.engine.host

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNull

/** How the `base64` field of `App.descrambleImage` becomes bytes: real base64, else one byte per character. */
class ImageBytesTest {
    private fun ascii(text: String) = text.encodeToByteArray()

    @Test
    fun `the canonical base64 vectors decode`() {
        val vectors =
            mapOf(
                "" to "",
                "Zg==" to "f",
                "Zm8=" to "fo",
                "Zm9v" to "foo",
                "Zm9vYg==" to "foob",
                "Zm9vYmE=" to "fooba",
                "Zm9vYmFy" to "foobar",
            )

        for ((encoded, plain) in vectors) assertContentEquals(ascii(plain), imageBytesOf(encoded), encoded)
    }

    @Test
    fun `plus and slash are part of the alphabet`() {
        assertContentEquals(byteArrayOf(0xFB.toByte(), 0xFF.toByte(), 0xBF.toByte()), imageBytesOf("+/+/"))
    }

    @Test
    fun `odd closing bits are accepted as the Dart decoder did`() {
        assertContentEquals(ascii("f"), imageBytesOf("Zh=="))
    }

    @Test
    fun `missing padding is not base64 and is read as a byte string`() {
        assertContentEquals(ascii("Zm8"), imageBytesOf("Zm8"))
        assertContentEquals(ascii("Zg"), imageBytesOf("Zg"))
    }

    @Test
    fun `more than two closing equals signs is a byte string`() {
        assertContentEquals(ascii("Zg==="), imageBytesOf("Zg==="))
        assertContentEquals(ascii("===="), imageBytesOf("===="))
        assertContentEquals(ascii("="), imageBytesOf("="))
    }

    @Test
    fun `an equals sign in the middle is a byte string`() {
        assertContentEquals(ascii("Zg==Zg=="), imageBytesOf("Zg==Zg=="))
    }

    @Test
    fun `a space or a line break makes it a byte string`() {
        assertContentEquals(ascii("Zm9v\n"), imageBytesOf("Zm9v\n"))
        assertContentEquals(ascii("Zm9v YmFy"), imageBytesOf("Zm9v YmFy"))
    }

    @Test
    fun `characters up to 255 are bytes and above that are refused`() {
        assertContentEquals(byteArrayOf(0x00, 0x7F, 0x80.toByte(), 0xFF.toByte()), imageBytesOf("\u0000\u007f\u0080ÿ"))
        assertNull(imageBytesOf("Ā"))
        assertNull(imageBytesOf("Zm9v€"))
    }
}
