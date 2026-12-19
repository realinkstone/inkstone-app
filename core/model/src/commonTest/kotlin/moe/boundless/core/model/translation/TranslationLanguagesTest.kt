package moe.boundless.core.model.translation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TranslationLanguagesTest {
    private val android = TranslationCatalog(apple = false)
    private val apple = TranslationCatalog(apple = true)

    @Test
    fun `android offers all 59 and apple its 19`() {
        assertEquals(59, android.offered.size)
        assertEquals(19, apple.offered.size)
        assertTrue(apple.offered.all { it.code in TranslationLanguages.appleCodes })
    }

    @Test
    fun `a language apple lacks is not offered there`() {
        assertNotNull(android.languageFor("cy"))
        assertNull(apple.languageFor("cy"))
        assertEquals("Welsh (Cymraeg)", apple.label("cy"))
    }

    @Test
    fun `a tag maps to the translator code`() {
        assertEquals("zh", android.translatorCodeFor("zh-Hant"))
        assertEquals("no", android.translatorCodeFor("nb"))
        assertEquals("he", android.translatorCodeFor("iw"))
        assertEquals("tl", android.translatorCodeFor("fil"))
        assertEquals("fr", android.translatorCodeFor("fr_CA"))
    }

    @Test
    fun `transliterated and unknown tags give nothing`() {
        assertNull(android.translatorCodeFor("ja-Latn"))
        assertNull(android.translatorCodeFor("ru-Latn"))
        assertNull(android.translatorCodeFor("und"))
        assertNull(android.translatorCodeFor(null))
        assertNull(android.translatorCodeFor("xx"))
        assertNull(apple.translatorCodeFor("cy"))
    }

    @Test
    fun `a target falls back to english`() {
        assertEquals("fr", android.normalize("FR"))
        assertEquals("en", android.normalize("xx"))
        assertEquals("en", apple.normalize("cy"))
        assertEquals("no", android.normalize("nn"))
    }

    @Test
    fun `the recognizer reads latin cjk and nothing else`() {
        assertEquals(OcrScript.Latin, TranslationLanguages.ocrScriptFor("fr"))
        assertEquals(OcrScript.Japanese, TranslationLanguages.ocrScriptFor("ja"))
        assertEquals(OcrScript.Korean, TranslationLanguages.ocrScriptFor("ko"))
        assertEquals(OcrScript.Chinese, TranslationLanguages.ocrScriptFor("zh"))
        assertNull(TranslationLanguages.ocrScriptFor("ru"))
        assertNull(TranslationLanguages.ocrScriptFor("ar"))
    }

    @Test
    fun `readable sources are the offered languages with a script`() {
        assertTrue(android.readableSources.none { it.code == "ru" })
        assertTrue(android.readableSources.any { it.code == "ja" })
        assertEquals(android.offered, android.novelSources)
    }

    @Test
    fun `a translation between two non english languages goes through english`() {
        assertEquals(setOf("ja", "fr", "en"), TranslationLanguages.packsFor("ja", "fr"))
        assertEquals(setOf("ja", "en"), TranslationLanguages.packsFor("ja", "en"))
        assertEquals(setOf("en", "fr"), TranslationLanguages.packsFor("en", "fr"))
    }

    @Test
    fun `right to left languages are named`() {
        assertTrue(TranslationLanguages.isRtl("ar"))
        assertFalse(TranslationLanguages.isRtl("fr"))
    }

    @Test
    fun `ocr script names round trip`() {
        for (script in OcrScript.entries) assertEquals(script, OcrScript.fromWire(script.wire))
        assertNull(OcrScript.fromWire("klingon"))
    }
}
