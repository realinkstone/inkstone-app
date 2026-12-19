package moe.boundless.core.model.tts

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SpeakerTagTest {
    private val names = listOf("Changjuan", "Lu Tingjie")

    @Test
    fun `a line is given to the named character after it`() {
        val line =
            SentenceSplitter.split("\"Is that really what he said?\" Changjuan asked.", names).first {
                it.kind ==
                    SegmentKind.Dialogue
            }
        assertEquals("Changjuan", line.speaker)
    }

    @Test
    fun `a line is given to the named character before it`() {
        val line = SentenceSplitter.split("Lu Tingjie said, \"We should go now.\"", names).first { it.kind == SegmentKind.Dialogue }
        assertEquals("Lu Tingjie", line.speaker)
    }

    @Test
    fun `no known name next to a line leaves it without a speaker`() {
        val line = SentenceSplitter.split("\"Wait,\" a stranger said.", names).first { it.kind == SegmentKind.Dialogue }
        assertNull(line.speaker)
    }
}
