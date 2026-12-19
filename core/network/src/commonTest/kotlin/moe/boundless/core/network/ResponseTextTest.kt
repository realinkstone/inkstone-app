package moe.boundless.core.network

import kotlin.test.Test
import kotlin.test.assertEquals

class ResponseTextTest {
    private val validUtf8 = "café ✓".encodeToByteArray()
    private val latin1 = byteArrayOf(0x63, 0x61, 0x66, 0xE9.toByte())

    private fun latin1Of(bytes: ByteArray): String = bytes.map { (it.toInt() and 0xFF).toChar() }.joinToString("")

    @Test
    fun `an image is always read byte for byte`() {
        assertEquals(latin1Of(validUtf8), decodeResponseText("image/jpeg", validUtf8))
    }

    @Test
    fun `audio video and fonts are read byte for byte`() {
        for (type in listOf("audio/mpeg", "video/mp4", "font/woff2", "application/octet-stream")) {
            assertEquals(latin1Of(validUtf8), decodeResponseText(type, validUtf8), type)
        }
    }

    @Test
    fun `bytes that happen to be valid UTF-8 are still one character each in an image`() {
        val body = byteArrayOf(0xC3.toByte(), 0xA9.toByte())
        assertEquals(2, decodeResponseText("image/png", body).length)
    }

    @Test
    fun `an image ignores a charset in its header`() {
        assertEquals(latin1Of(validUtf8), decodeResponseText("image/png; charset=utf-8", validUtf8))
    }

    @Test
    fun `a type in capitals is still an image`() {
        assertEquals(latin1Of(validUtf8), decodeResponseText("IMAGE/PNG", validUtf8))
    }

    @Test
    fun `a declared charset is used`() {
        assertEquals("café", decodeResponseText("text/html; charset=iso-8859-1", latin1))
        assertEquals("café", decodeResponseText("text/html; charset=ISO-8859-1", latin1))
    }

    @Test
    fun `a quoted charset is used`() {
        assertEquals("café", decodeResponseText("text/html; charset=\"iso-8859-1\"", latin1))
    }

    @Test
    fun `a declared charset wins over the type default`() {
        assertEquals("café", decodeResponseText("application/json; charset=iso-8859-1", latin1))
    }

    @Test
    fun `a declared UTF-8 charset reads UTF-8`() {
        assertEquals("café ✓", decodeResponseText("text/plain; charset=UTF-8", validUtf8))
    }

    @Test
    fun `an unknown charset falls back to the rule for the type`() {
        assertEquals("café ✓", decodeResponseText("text/html; charset=no-such-charset", validUtf8))
    }

    @Test
    fun `text types without a charset are UTF-8`() {
        for (type in listOf("text/html", "text/plain", "application/json", "application/javascript", "application/xml")) {
            assertEquals("café ✓", decodeResponseText(type, validUtf8), type)
        }
    }

    @Test
    fun `json and xml suffix types are UTF-8`() {
        assertEquals("café ✓", decodeResponseText("application/vnd.api+json", validUtf8))
        assertEquals("café ✓", decodeResponseText("application/atom+xml", validUtf8))
    }

    @Test
    fun `a text type with broken UTF-8 gets replacement characters`() {
        assertEquals("caf�", decodeResponseText("text/html", latin1))
    }

    @Test
    fun `a missing type tries UTF-8 first`() {
        assertEquals("café ✓", decodeResponseText(null, validUtf8))
    }

    @Test
    fun `an unknown type tries UTF-8 first`() {
        assertEquals("café ✓", decodeResponseText("application/x-unknown", validUtf8))
    }

    @Test
    fun `a missing type falls back to ISO-8859-1 when the bytes are not UTF-8`() {
        assertEquals("café", decodeResponseText(null, latin1))
        assertEquals("café", decodeResponseText("application/x-unknown", latin1))
    }

    @Test
    fun `an empty body is an empty string`() {
        assertEquals("", decodeResponseText("text/html", ByteArray(0)))
        assertEquals("", decodeResponseText("image/png", ByteArray(0)))
        assertEquals("", decodeResponseText(null, ByteArray(0)))
    }

    @Test
    fun `every byte value survives as one character in an image`() {
        val all = ByteArray(256) { it.toByte() }
        val text = decodeResponseText("image/jpeg", all)
        assertEquals(256, text.length)
        assertEquals(List(256) { it }, text.map { it.code })
    }
}
