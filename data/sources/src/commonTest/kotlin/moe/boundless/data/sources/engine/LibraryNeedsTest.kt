package moe.boundless.data.sources.engine

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A load evaluates a library only for a source that can reach it. */
class LibraryNeedsTest {
    @Test
    fun `a source that names neither library loads neither`() {
        val code = "module.exports.Source = class { async getPopular() { return await fetch('x'); } };"

        assertFalse(LibraryNeeds.cheerio(code))
        assertFalse(LibraryNeeds.cryptoJs(code))
    }

    @Test
    fun `cheerio is loaded for a source that names it and cryptojs is not`() {
        val code = "const \$ = cheerio.load(html);"

        assertTrue(LibraryNeeds.cheerio(code))
        assertFalse(LibraryNeeds.cryptoJs(code))
    }

    @Test
    fun `cryptojs is loaded for a source that names it and cheerio is not`() {
        val code = "const h = CryptoJS.MD5('a').toString();"

        assertTrue(LibraryNeeds.cryptoJs(code))
        assertFalse(LibraryNeeds.cheerio(code))
    }

    @Test
    fun `a source that builds names at run time keeps both libraries`() {
        for (code in listOf(
            "g['\\x63heerio']",
            "eval(name)",
            "new Function(body)",
            "globalThis[name]",
            "self[name]",
            "window[name]",
            "'\\u0063'",
        )) {
            assertTrue(LibraryNeeds.cheerio(code), code)
            assertTrue(LibraryNeeds.cryptoJs(code), code)
        }
    }

    @Test
    fun `an accented letter escape alone is not dynamic`() {
        assertFalse(LibraryNeeds.cheerio("const t = 'caf\\u00e9';"))
    }
}
