package moe.boundless.core.model.tts

import kotlin.test.Test
import kotlin.test.assertEquals

class SentenceSplitterCjkTest {
    @Test
    fun `full width marks end a sentence with no space after`() {
        assertEquals(listOf("他走了。", "她没有回头！", "为什么？"), SentenceSplitter.sentences("他走了。她没有回头！为什么？"))
    }

    @Test
    fun `a first line that only starts with Part is narration`() {
        val first = SentenceSplitter.split("Part of me wanted to run.").first()
        assertEquals(SegmentKind.Narration, first.kind)
    }

    @Test
    fun `chapter lines with a number are still headings`() {
        assertEquals(SegmentKind.Heading, SentenceSplitter.split("Chapter 12: The Gate").first().kind)
        assertEquals(SegmentKind.Heading, SentenceSplitter.split("Prologue").first().kind)
        assertEquals(SegmentKind.Heading, SentenceSplitter.split("Part Two").first().kind)
    }
}
