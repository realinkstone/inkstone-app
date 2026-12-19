package moe.boundless.core.model.tts

import kotlin.test.Test
import kotlin.test.assertEquals

class VocalSoundsTest {
    private fun say(text: String) = PronunciationEngine.apply(text, VocalSounds.entries).text

    @Test
    fun `laughs and hums are respelled as sounds`() {
        assertEquals("heh, heh, heh", say("hehehe"))
        assertEquals("foo, foo, foo", say("fufufu"))
        assertEquals("oo, foo, foo", say("ufufufu"))
        assertEquals("hmm", say("hmmmmm"))
        assertEquals("keh, keh, keh", say("kekeke"))
    }

    @Test
    fun `words that only look like a sound are left alone`() {
        assertEquals("Hello there, he said.", say("Hello there, he said."))
        assertEquals("They were happy.", say("They were happy."))
        assertEquals("Kyle and Hugh.", say("Kyle and Hugh."))
    }

    @Test
    fun `a sound inside a sentence keeps the rest`() {
        assertEquals("He laughed, heh, heh, heh, and left.", say("He laughed, hehehe, and left."))
    }
}
