package moe.boundless.core.js

import okio.ByteString.Companion.encodeUtf8
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class JsLibrariesTest {
    @Test
    fun `the cheerio chunks rejoin to the original file`() {
        val source = JsLibraries.cheerio()

        assertEquals(JsLibraries.cheerioLength, source.length)
        assertEquals(JsLibraries.cheerioSha256, source.encodeUtf8().sha256().hex())
    }

    @Test
    fun `the crypto js chunks rejoin to the original file including its non ascii character`() {
        val source = JsLibraries.cryptoJs()

        assertEquals(JsLibraries.cryptoJsLength, source.length)
        assertEquals(JsLibraries.cryptoJsSha256, source.encodeUtf8().sha256().hex())
        assertTrue(source.any { it.code > 0x7F })
    }

    @Test
    fun `each library starts with the global it defines`() {
        assertTrue(JsLibraries.cheerio().startsWith("var cheerio = "))
        assertTrue(JsLibraries.cryptoJs().startsWith("var CryptoJS="))
    }
}
