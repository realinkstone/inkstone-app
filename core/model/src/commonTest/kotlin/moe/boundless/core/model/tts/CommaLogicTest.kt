package moe.boundless.core.model.tts

import kotlin.test.Test
import kotlin.test.assertEquals

class CommaLogicTest {
    private fun texts(s: String) = SentenceSplitter.split(s).map { it.text }

    @Test
    fun `a long sentence is cut at the comma between two clauses`() {
        assertEquals(
            listOf("He walked into the quiet room,", "and the old clock began to chime loudly."),
            texts("He walked into the quiet room, and the old clock began to chime loudly."),
        )
    }

    @Test
    fun `short openers numbers and tags are left whole`() {
        assertEquals(listOf("Yes, sir, right away."), texts("Yes, sir, right away."))
        assertEquals(listOf("He paid 1,000 gold coins for the horse."), texts("He paid 1,000 gold coins for the horse."))
    }

    @Test
    fun `the comma pause is the one from the settings`() {
        val pauses = PauseSettings(commaMs = 321)
        assertEquals(321, ListenTiming.pauseAfter(SpeechSegment("He walked into the quiet room,", SegmentKind.Narration), pauses))
    }
}
