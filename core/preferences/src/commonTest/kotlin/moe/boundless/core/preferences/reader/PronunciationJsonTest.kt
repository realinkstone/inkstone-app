package moe.boundless.core.preferences.reader

import moe.boundless.core.model.tts.MatchKind
import moe.boundless.core.model.tts.PronunciationEntry
import moe.boundless.core.model.tts.PronunciationScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PronunciationJsonTest {
    private val sample =
        listOf(
            PronunciationEntry("1", "Duge", "doo-guh", ipa = "duːɡə", note = "the cook"),
            PronunciationEntry(
                "2",
                "杜哥",
                "doo-guh",
                kind = MatchKind.Phrase,
                caseSensitive = true,
                scope = PronunciationScope.Title,
                scopeKey = "src|m1",
                enabled = false,
            ),
            PronunciationEntry("3", "\\d+", "number", kind = MatchKind.Regex, scope = PronunciationScope.Source, scopeKey = "src"),
        )

    @Test
    fun `entries round trip through the stored text`() {
        assertEquals(sample, PronunciationJson.decode(PronunciationJson.encode(sample)))
    }

    @Test
    fun `reading is lenient about damage and unknown values`() {
        assertTrue(PronunciationJson.decode(null).isEmpty())
        assertTrue(PronunciationJson.decode("not json").isEmpty())
        assertTrue(PronunciationJson.decode("{\"a\":1}").isEmpty())
        val text =
            """[{"id":"a","match":"x","say":"y","kind":"Nonsense","scope":"Nowhere","extra":1},""" +
                """{"id":"","match":"z"},{"match":"q"},{"id":"b","match":""},5]"""
        val read = PronunciationJson.decode(text)
        assertEquals(1, read.size)
        assertEquals(MatchKind.Word, read[0].kind)
        assertEquals(PronunciationScope.Global, read[0].scope)
        assertTrue(read[0].enabled)
    }

    @Test
    fun `no more than the limit are kept`() {
        val many = List(PronunciationJson.MAX_ENTRIES + 10) { PronunciationEntry("id$it", "w$it", "s") }
        assertEquals(PronunciationJson.MAX_ENTRIES, PronunciationJson.decode(PronunciationJson.encode(many)).size)
    }
}
