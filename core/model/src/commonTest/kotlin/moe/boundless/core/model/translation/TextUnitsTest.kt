package moe.boundless.core.model.translation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TextUnitsTest {
    @Test
    fun `a short paragraph is one unit`() {
        val plan = TextUnits.plan(listOf("Hello there."), source = "en", target = "fr")
        assertEquals(listOf("Hello there."), plan.units)
        assertEquals(listOf(listOf(0)), plan.paragraphUnits)
    }

    @Test
    fun `a scene break and a blank paragraph are skipped`() {
        val plan = TextUnits.plan(listOf("* * *", "", "Hello."), source = "en", target = "fr")
        assertEquals(listOf(emptyList(), emptyList(), listOf(0)), plan.paragraphUnits)
    }

    @Test
    fun `identical paragraphs share a unit`() {
        val plan = TextUnits.plan(listOf("Same.", "Other.", "Same."), source = "en", target = "fr")
        assertEquals(2, plan.units.size)
        assertEquals(listOf(listOf(0), listOf(1), listOf(0)), plan.paragraphUnits)
    }

    @Test
    fun `a long paragraph is cut at sentences into units within the limit`() {
        // Each sentence differs, because identical units of a chapter are translated once.
        val text = (1..30).joinToString(" ") { "This is sentence number $it and it is fairly long and chatty." }
        val plan = TextUnits.plan(listOf(text), source = "en", target = "fr")
        assertTrue(plan.units.size > 1)
        assertTrue(plan.units.all { it.length <= TextUnits.MAX_CHARS })
        assertTrue(plan.units.all { it.endsWith(".") })
    }

    @Test
    fun `cjk uses the smaller limit and cuts at the hard stops`() {
        val text = (1..60).joinToString("") { "これは長い文です$it。" }
        val plan = TextUnits.plan(listOf(text), source = "ja", target = "en")
        assertTrue(plan.units.size > 1)
        assertTrue(plan.units.all { it.length <= TextUnits.MAX_CHARS_CJK })
    }

    @Test
    fun `latin text in a non latin book is a watermark and skipped`() {
        val plan = TextUnits.plan(listOf("Read more at example.com", "Привет, как дела?"), source = "ru", target = "en")
        assertEquals(listOf(emptyList(), listOf(0)), plan.paragraphUnits)
    }

    @Test
    fun `an abbreviation does not end a sentence`() {
        assertEquals(listOf("Dr. Smith came home.", "He sat down."), TextUnits.splitIntoSentences("Dr. Smith came home. He sat down."))
    }

    @Test
    fun `closing quotes stay with their sentence`() {
        assertEquals(listOf("\"Go now!\" he said.", "She left."), TextUnits.splitIntoSentences("\"Go now!\" he said. She left."))
    }

    @Test
    fun `assemble puts units back and falls back to the original`() {
        val paragraphs = listOf("Hello.", "* * *", "Bye.")
        val plan = TextUnits.plan(paragraphs, source = "en", target = "fr")
        assertEquals(listOf("Bonjour.", "* * *", "Au revoir."), plan.assemble(paragraphs, listOf("Bonjour.", "Au revoir.")))
        assertEquals(listOf("Bonjour.", "* * *", "Bye."), plan.assemble(paragraphs, listOf("Bonjour.", null)))
    }

    @Test
    fun `a target without spaces joins units with nothing`() {
        val plan = TextUnits.plan(listOf("a"), source = "en", target = "ja")
        assertEquals("", plan.joiner)
        assertEquals(" ", TextUnits.plan(listOf("a"), source = "en", target = "fr").joiner)
    }

    @Test
    fun `language samples skip short lines and headings`() {
        val paragraphs =
            listOf("Chapter 1", "The rain had not stopped for three days, and the road had turned to mud.") +
                List(8) { "Another long paragraph of ordinary prose goes here, number $it." }
        val samples = TextUnits.languageSamples(paragraphs)
        assertTrue(samples.isNotEmpty())
        assertTrue(samples.all { it.length <= TextUnits.LANGUAGE_SAMPLE_CHARS })
        assertTrue(samples.none { it.contains("Chapter 1") })
    }

    @Test
    fun `a chapter of only short lines is still sampled`() {
        assertTrue(TextUnits.languageSamples(listOf("Hi", "Yes", "No")).isNotEmpty())
        assertTrue(TextUnits.languageSamples(listOf("***", "---")).isEmpty())
    }

    @Test
    fun `kana is what makes han text japanese`() {
        assertTrue(TextUnits.hasKana("これは日本語です"))
        assertFalse(TextUnits.hasKana("这是中文"))
        assertFalse(TextUnits.hasKana("plain english"))
    }

    @Test
    fun `script scores count characters of that script`() {
        val result =
            RecognitionResult(
                100,
                100,
                OcrScript.Latin,
                listOf(RecognizedBlock(listOf(RecognizedLine("Hello こんにちは", TextRect(0.0, 0.0, 10.0, 10.0))))),
            )
        assertEquals(5, TextUnits.scriptScore(result, OcrScript.Latin))
        assertEquals(5, TextUnits.scriptScore(result, OcrScript.Japanese))
        assertEquals(0, TextUnits.scriptScore(result, OcrScript.Korean))
        assertTrue(TextUnits.pageHasKana(result))
    }
}
