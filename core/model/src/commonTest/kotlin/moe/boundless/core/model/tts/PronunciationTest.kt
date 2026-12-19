package moe.boundless.core.model.tts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PronunciationTest {
    private fun entry(
        match: String,
        say: String,
        ipa: String? = null,
        kind: MatchKind = MatchKind.Word,
        scope: PronunciationScope = PronunciationScope.Global,
        scopeKey: String? = null,
        caseSensitive: Boolean = false,
        enabled: Boolean = true,
        id: String = match,
    ) = PronunciationEntry(id, match, say, ipa, kind, caseSensitive, scope, scopeKey, enabled)

    @Test
    fun `a name is respelled whole word and case insensitive by default`() {
        val out = PronunciationEngine.apply("Duge went in. Then duge's friend said Dugeson was late.", listOf(entry("duge", "doo-guh")))
        assertEquals("doo-guh went in. Then doo-guh's friend said Dugeson was late.", out.text)
    }

    @Test
    fun `chinese characters are matched anywhere because there are no spaces`() {
        val out = PronunciationEngine.apply("他叫杜哥，大家都知道杜哥。", listOf(entry("杜哥", "doo-guh")))
        assertEquals("他叫doo-guh，大家都知道doo-guh。", out.text)
    }

    @Test
    fun `the longest match wins and what is put in is not searched again`() {
        val entries = listOf(entry("Du", "doo"), entry("Du Ge", "doo guh"), entry("guh", "GUH"))
        assertEquals("doo guh met doo", PronunciationEngine.apply("Du Ge met Du", entries).text)
    }

    @Test
    fun `a title entry beats a source entry beats a general one for the same text`() {
        val entries =
            listOf(
                entry("Lin", "lin-general", id = "g"),
                entry("Lin", "lin-source", scope = PronunciationScope.Source, scopeKey = "src", id = "s"),
                entry("Lin", "lin-title", scope = PronunciationScope.Title, scopeKey = "src|m1", id = "t"),
            )
        assertEquals("lin-title", PronunciationEngine.apply("Lin", PronunciationEngine.select(entries, "src", "src|m1")).text)
        assertEquals("lin-source", PronunciationEngine.apply("Lin", PronunciationEngine.select(entries, "src", "src|m2")).text)
        assertEquals("lin-general", PronunciationEngine.apply("Lin", PronunciationEngine.select(entries, "other", "other|x")).text)
    }

    @Test
    fun `select drops disabled empty and out of scope entries`() {
        val entries =
            listOf(
                entry("a", "x", enabled = false),
                entry("", "x"),
                entry("b", "y", scope = PronunciationScope.Source, scopeKey = "src"),
                entry("c", "z"),
            )
        assertEquals(listOf("c"), PronunciationEngine.select(entries, "other", null).map { it.match })
        assertEquals(listOf("b", "c"), PronunciationEngine.select(entries, "src", null).map { it.match })
    }

    @Test
    fun `case sensitive phrase and regex kinds`() {
        assertEquals("Ai and ay eye", PronunciationEngine.apply("Ai and AI", listOf(entry("AI", "ay eye", caseSensitive = true))).text)
        assertEquals("a-X-d", PronunciationEngine.apply("abcd", listOf(entry("bc", "-X-", kind = MatchKind.Phrase))).text)
        assertEquals("abcd", PronunciationEngine.apply("abcd", listOf(entry("bc", "-X-"))).text)
        assertEquals("Chapter [n]", PronunciationEngine.apply("Chapter 12", listOf(entry("\\d+", "[n]", kind = MatchKind.Regex))).text)
        assertEquals("keep (", PronunciationEngine.apply("keep (", listOf(entry("(", "x", kind = MatchKind.Regex))).text)
    }

    @Test
    fun `hyphen styles for an engine that reads a hyphen as a pause`() {
        val e = listOf(entry("duge", "doo-guh"))
        assertEquals("doo guh", PronunciationEngine.apply("duge", e, EngineCapabilities(hyphen = HyphenStyle.Space)).text)
        assertEquals("dooguh", PronunciationEngine.apply("duge", e, EngineCapabilities(hyphen = HyphenStyle.Join)).text)
        assertEquals("doo-guh", PronunciationEngine.apply("duge", e).text)
    }

    @Test
    fun `an ipa engine gets a span and the original word while a plain engine gets the respelling`() {
        val e = listOf(entry("Duge", "doo-guh", ipa = "duːɡə"))
        val ipaEngine = PronunciationEngine.apply("Hello Duge, hi.", e, EngineCapabilities(supportsIpa = true))
        assertEquals("Hello Duge, hi.", ipaEngine.text)
        assertEquals(listOf(IpaSpan(6, 10, "duːɡə")), ipaEngine.spans)
        val plain = PronunciationEngine.apply("Hello Duge, hi.", e)
        assertEquals("Hello doo-guh, hi.", plain.text)
        assertTrue(plain.spans.isEmpty())
        // An entry that has only phonemes says the original word on an engine without them.
        assertEquals("Duge", PronunciationEngine.apply("Duge", listOf(entry("Duge", "", ipa = "duːɡə"))).text)
    }

    // Pinyin

    @Test
    fun `pinyin names get an english respelling`() {
        assertEquals("doo-guh", PinyinRespeller.suggest("duge"))
        assertEquals("Doo-guh", PinyinRespeller.suggest("Duge"))
        assertEquals("Lee Way", PinyinRespeller.suggest("Li Wei"))
        assertEquals("Jahng Way", PinyinRespeller.suggest("Zhang Wei"))
        assertEquals("Shyow Meeng", PinyinRespeller.suggest("Xiao Ming"))
        assertEquals("Chun", PinyinRespeller.suggest("Chen"))
        assertEquals("Shur", PinyinRespeller.suggest("Shi"))
        assertEquals("Dzuh", PinyinRespeller.suggest("Zi"))
        assertEquals("Yewn", PinyinRespeller.suggest("Yun"))
        assertEquals("Shyweh", PinyinRespeller.suggest("Xue"))
        assertEquals("Wahng", PinyinRespeller.suggest("Wang"))
        assertEquals("Jew", PinyinRespeller.suggest("Ju"))
    }

    @Test
    fun `a word that is not pinyin has no suggestion`() {
        assertNull(PinyinRespeller.suggest("Xyzzy"))
        assertNull(PinyinRespeller.suggest(""))
        assertNull(PinyinRespeller.suggest("Cat3"))
    }

    // Suggestions and the text form

    @Test
    fun `names that repeat mid sentence are suggested and known ones are left out`() {
        val text = "The road was long. Then Duge saw Mara. Duge called to Mara again. Duge laughed. Mara left, and Tomorrow came."
        val found = NameSuggestions.find(text, known = setOf("mara"))
        assertEquals(listOf("Duge"), found.map { it.text })
        assertEquals(3, found.first().count)
        assertEquals("Doo-guh", found.first().suggestion)
    }

    @Test
    fun `repeating han names are suggested`() {
        val found = NameSuggestions.find("杜哥来了。杜哥说话。杜哥走了。别人也来了。")
        assertTrue(found.any { it.text == "杜哥" && it.cjk })
    }

    @Test
    fun `the bulk text form round trips and skips comments and bad lines`() {
        val text = "# my names\nduge = doo-guh\n杜哥=doo-guh\nXiao Ming = shyow meeng | ʃjaʊ mɪŋ\nnonsense\n= nothing\n"
        val entries = PronunciationBulk.parse(text, PronunciationScope.Title, "src|m1")
        assertEquals(listOf("duge", "杜哥", "Xiao Ming"), entries.map { it.match })
        assertEquals("ʃjaʊ mɪŋ", entries.last().ipa)
        assertTrue(entries.all { it.scope == PronunciationScope.Title && it.scopeKey == "src|m1" })
        val again = PronunciationBulk.parse(PronunciationBulk.format(entries))
        assertEquals(entries.map { Triple(it.match, it.say, it.ipa) }, again.map { Triple(it.match, it.say, it.ipa) })
    }
}
