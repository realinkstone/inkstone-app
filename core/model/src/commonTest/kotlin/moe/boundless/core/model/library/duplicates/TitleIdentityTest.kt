package moe.boundless.core.model.library.duplicates

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TitleIdentityTest {
    private fun same(
        a: String,
        b: String,
    ) = sameBookTitle(a, b)

    @Test
    fun `case spacing and punctuation do not matter`() {
        assertTrue(same("Solo Leveling", "solo  leveling"))
        assertTrue(same("Solo Leveling", "SOLO-LEVELING"))
        assertTrue(same("Tower of God", "Tower Of God!"))
    }

    @Test
    fun `accents and width are folded`() {
        assertTrue(same("Café Sua", "Cafe Sua"))
        assertTrue(same("ＳＯＬＯ Leveling", "Solo Leveling"))
    }

    @Test
    fun `html entities are decoded`() {
        assertTrue(same("Tom &amp; Jerry", "Tom & Jerry"))
        assertTrue(same("Rock &#39;n&#39; Roll", "Rock n Roll"))
    }

    @Test
    fun `a leading article does not matter`() {
        assertTrue(same("The Beginning After The End", "Beginning After The End"))
    }

    @Test
    fun `a year and a medium word are dropped`() {
        assertTrue(same("Omniscient Reader [2020]", "Omniscient Reader"))
        assertTrue(same("Omniscient Reader (Manhwa)", "Omniscient Reader"))
        assertTrue(same("Omniscient Reader (Ongoing)", "Omniscient Reader"))
    }

    @Test
    fun `an official tag is an edition like the Flutter finder`() {
        assertFalse(same("Omniscient Reader (Official)", "Omniscient Reader"))
        assertTrue(same("Omniscient Reader (Official)", "Omniscient Reader [Official]"))
    }

    @Test
    fun `a sequel or a number keeps two titles apart`() {
        assertFalse(same("Tower of God", "Tower of God 2"))
        assertFalse(same("Tower of God Season 2", "Tower of God"))
        assertFalse(same("Dragon Ball 3", "Dragon Ball 4"))
        assertTrue(same("Tower of God", "Tower of God Season 1"))
    }

    @Test
    fun `a colored edition is another entry`() {
        assertFalse(same("Solo Leveling", "Solo Leveling (Colored)"))
        assertTrue(same("Solo Leveling (Colored)", "Solo Leveling [Color]"))
    }

    @Test
    fun `a raw or foreign language edition is another entry`() {
        assertFalse(same("Solo Leveling", "Solo Leveling (Raw)"))
        assertFalse(same("Solo Leveling", "Solo Leveling (Spanish)"))
    }

    @Test
    fun `a novel tag keeps the novel apart from the comic`() {
        assertFalse(same("Omniscient Reader", "Omniscient Reader (Novel)"))
        assertTrue(same("Omniscient Reader (Novel)", "Omniscient Reader - Light Novel"))
    }

    @Test
    fun `a title under three letters never matches`() {
        assertFalse(same("Ab", "Ab"))
        assertTrue(same("Abc", "ABC"))
    }

    @Test
    fun `an empty or blank title is never a book`() {
        assertFalse(same("", ""))
        assertFalse(same("   ", "   "))
        assertTrue(normalizeTitle("").isEmpty)
    }

    @Test
    fun `a title made only of a tag keeps its words`() {
        assertEquals("raw", normalizeTitle("(Raw)").key)
    }

    @Test
    fun `japanese titles fold kana and width`() {
        assertTrue(same("ワンピース", "わんぴーす"))
        assertTrue(same("ﾜﾝﾋﾟｰｽ", "ワンピース"))
    }

    @Test
    fun `korean jamo are composed`() {
        assertTrue(same("\u1112\u1161\u11AB\u1100\u1173\u11AF\u1102\u1161\u11AF", "\uD55C\uAE00\uB0A0"))
    }

    @Test
    fun `the script is the dominant one`() {
        assertEquals(TitleScript.Latin, normalizeTitle("Solo Leveling").script)
        assertEquals(TitleScript.Hangul, normalizeTitle("나 혼자만 레벨업").script)
        assertEquals(TitleScript.Cjk, normalizeTitle("进击的巨人").script)
        assertEquals(TitleScript.None, normalizeTitle("12345").script)
    }

    @Test
    fun `roman and keyworded sequels read as numbers`() {
        assertEquals(2, normalizeTitle("Overlord II").sequel)
        assertEquals(3, normalizeTitle("Overlord Season 3").sequel)
        assertEquals(4, normalizeTitle("Overlord Part 4").sequel)
        assertEquals(2, normalizeTitle("Overlord S2").sequel)
        assertEquals(90, normalizeTitle("Attack Final Season").sequel)
    }

    @Test
    fun `a title never throws on odd input`() {
        for (odd in listOf("&#x110000;", "&#0;", "((((", "))))", "[]", "{}", "😀 emoji 😀", "-", ":", " : - : ")) {
            normalizeTitle(odd)
        }
    }
}
