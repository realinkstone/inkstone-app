package moe.boundless.core.model.tts

import kotlin.test.Test
import kotlin.test.assertEquals

class SpeechNormalizeTest {
    @Test
    fun `a stutter loses the spelled letter and a different hyphenated word stays`() {
        assertEquals("What is this", SpeechTextPrep.normalize("W-What is this"))
        assertEquals("Spider-Man came", SpeechTextPrep.normalize("Spider-Man came"))
    }

    @Test
    fun `stretched sounds and marks are cut and emphasis stars go`() {
        assertEquals("Nooo", SpeechTextPrep.normalize("Nooooooo"))
        assertEquals("Why?", SpeechTextPrep.normalize("Why?!?!"))
        assertEquals("It is real", SpeechTextPrep.normalize("It is *real*"))
        assertEquals("Wait\u2026", SpeechTextPrep.normalize("Wait. . ."))
    }
}
