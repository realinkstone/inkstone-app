package moe.boundless.data.metadata

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FuzzyTitlesTest {
    private val reZeroEx =
        listOf(
            "Re:Zero kara Hajimeru Isekai Seikatsu Ex",
            "Re:ZERO -Starting Life in Another World- Ex",
            "Re:ゼロから始める異世界生活Ex",
            "Re: Life in a different world from zero Ex",
        )

    @Test
    fun `the exact name matches however it is spelled`() {
        assertTrue(FuzzyTitles.matches("Re:Zero kara Hajimeru Isekai Seikatsu Ex", reZeroEx))
        assertTrue(FuzzyTitles.matches("re zero kara hajimeru isekai seikatsu ex", reZeroEx))
    }

    @Test
    fun `a short form of the English name matches`() {
        assertTrue(FuzzyTitles.matches("Re:Zero Ex", reZeroEx))
        assertTrue(FuzzyTitles.matches("rezero starting life ex", reZeroEx))
        assertTrue(FuzzyTitles.matches("re zero ex", listOf("Rezero Ex")))
    }

    @Test
    fun `the start of the name and a few words of it match`() {
        assertTrue(FuzzyTitles.matches("Re:Zero kara Hajimeru", reZeroEx))
        assertTrue(FuzzyTitles.matches("hajime isekai", reZeroEx))
    }

    @Test
    fun `one letter wrong in a long word still matches`() {
        assertTrue(FuzzyTitles.matches("sousou no freiren", listOf("Sousou no Frieren")))
        assertTrue(FuzzyTitles.matches("sousou no frieen", listOf("Sousou no Frieren")))
        assertTrue(FuzzyTitles.matches("sosu no frieren", listOf("Sousou no Frieren")).not())
    }

    @Test
    fun `another work does not match`() {
        assertFalse(FuzzyTitles.matches("Re:Zero Ex", listOf("Solo Leveling", "Only I Level Up")))
        assertFalse(FuzzyTitles.matches("Frieren", listOf("Fire Force")))
    }

    @Test
    fun `a name too short to stand for a work matches nothing`() {
        assertFalse(FuzzyTitles.matches("ex", reZeroEx))
        assertFalse(FuzzyTitles.matches("re", reZeroEx))
        assertFalse(FuzzyTitles.matches("  ", reZeroEx))
    }

    @Test
    fun `a native name matches by its characters`() {
        assertTrue(FuzzyTitles.matches("異世界生活", reZeroEx))
    }

    @Test
    fun `the words are runs of letters and digits in lower case`() {
        assertEquals(listOf("re", "zero", "2nd", "season"), FuzzyTitles.words("Re:Zero -2nd Season-"))
        assertEquals("rezero2nd", FuzzyTitles.compact("Re:Zero 2nd"))
    }

    @Test
    fun `one letter apart is a change an addition a loss or a swap`() {
        assertTrue(FuzzyTitles.withinOne("frieren", "freiren"))
        assertTrue(FuzzyTitles.withinOne("frieren", "friereen"))
        assertTrue(FuzzyTitles.withinOne("frieren", "frieen"))
        assertTrue(FuzzyTitles.withinOne("frieren", "frioren"))
        assertFalse(FuzzyTitles.withinOne("frieren", "fireren2"))
        assertTrue(FuzzyTitles.withinOne("frieren", "friere"))
        assertFalse(FuzzyTitles.withinOne("frieren", "frier"))
    }
}
