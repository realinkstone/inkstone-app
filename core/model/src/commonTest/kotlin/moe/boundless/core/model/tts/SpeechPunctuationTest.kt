package moe.boundless.core.model.tts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SpeechPunctuationTest {
    @Test
    fun `a paragraph of dots is a silent beat and not words`() {
        val segments = SentenceSplitter.split("He waited.\n\n...\n\nThen he left.")
        assertEquals(SegmentKind.SceneBreak, segments[1].kind)
        assertTrue(segments.none { it.text.contains("...") })
    }

    @Test
    fun `an ellipsis ends the piece with its own longer pause`() {
        val pauses = PauseSettings()
        val piece = SpeechSegment("I have no idea...", SegmentKind.Dialogue)
        assertEquals(pauses.ellipsisMs, ListenTiming.pauseAfter(piece, pauses))
    }

    @Test
    fun `a dash that breaks a sentence splits it and pauses at the dash`() {
        val parts = SentenceSplitter.split("\"I thought—it was over,\" she said.").filter { it.text.isNotBlank() }.map { it.text }
        assertEquals("I thought—", parts.first())
        assertEquals(PauseSettings().dashMs, ListenTiming.pauseAfter(SpeechSegment(parts.first(), SegmentKind.Dialogue), PauseSettings()))
    }
}
