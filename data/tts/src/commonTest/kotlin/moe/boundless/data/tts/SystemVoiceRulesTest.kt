package moe.boundless.data.tts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SystemVoiceRulesTest {
    private fun v(
        name: String,
        quality: Int = 1,
        language: String = "en-US",
        id: String = "id.$name",
    ) = RawSystemVoice(id, name, language, quality)

    @Test
    fun `novelty robotic and eloquence voices are hidden and real ones are not`() {
        assertTrue(SystemVoiceRules.isHidden("Bubbles", "x"))
        assertTrue(SystemVoiceRules.isHidden("Fred", "x"))
        assertTrue(SystemVoiceRules.isHidden("Anything", "com.apple.eloquence.en-US.Rocko"))
        assertFalse(SystemVoiceRules.isHidden("Samantha", "com.apple.voice.compact.en-US.Samantha"))
        assertFalse(SystemVoiceRules.isHidden("Ava", "com.apple.voice.premium.en-US.Ava"))
    }

    @Test
    fun `voices are arranged best quality first then by language and name`() {
        val arranged =
            SystemVoiceRules.arrange(
                listOf(
                    v("Samantha"),
                    v("Bubbles"),
                    v("Zoe", quality = 3),
                    v("Allison", quality = 2),
                    v("Aaron"),
                    v("Daniel", language = "en-GB"),
                    v("Ava", quality = 3),
                ),
            )
        assertEquals(listOf("Ava", "Zoe", "Allison", "Daniel", "Aaron", "Samantha"), arranged.map { it.name })
    }

    @Test
    fun `quality labels`() {
        assertEquals("Premium", SystemVoiceRules.qualityLabel(3))
        assertEquals("Enhanced", SystemVoiceRules.qualityLabel(2))
        assertEquals("", SystemVoiceRules.qualityLabel(1))
        assertEquals(3, SystemVoiceRules.rank(9))
        assertEquals(1, SystemVoiceRules.rank(0))
    }
}
