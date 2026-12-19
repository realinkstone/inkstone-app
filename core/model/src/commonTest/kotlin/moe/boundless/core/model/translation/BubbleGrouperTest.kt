package moe.boundless.core.model.translation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BubbleGrouperTest {
    private fun line(
        text: String,
        left: Double,
        top: Double,
        width: Double,
        height: Double,
    ) = RecognizedLine(text, TextRect(left, top, left + width, top + height))

    private fun page(
        blocks: List<RecognizedBlock>,
        script: OcrScript = OcrScript.Latin,
    ) = RecognitionResult(1000, 1500, script, blocks)

    @Test
    fun `lines of one block make one bubble joined with spaces`() {
        val block = RecognizedBlock(listOf(line("HELLO", 100.0, 100.0, 200.0, 40.0), line("THERE", 100.0, 145.0, 200.0, 40.0)))
        val bubbles = BubbleGrouper.group(page(listOf(block)))
        assertEquals(1, bubbles.size)
        assertEquals("HELLO THERE", bubbles.single().text)
    }

    @Test
    fun `close lines of different blocks join and far ones do not`() {
        val near =
            listOf(
                RecognizedBlock(listOf(line("First line", 100.0, 100.0, 300.0, 40.0))),
                RecognizedBlock(listOf(line("second line", 100.0, 150.0, 300.0, 40.0))),
            )
        assertEquals(1, BubbleGrouper.group(page(near)).size)
        val far =
            listOf(
                RecognizedBlock(listOf(line("First line", 100.0, 100.0, 300.0, 40.0))),
                RecognizedBlock(listOf(line("second line", 100.0, 900.0, 300.0, 40.0))),
            )
        assertEquals(2, BubbleGrouper.group(page(far)).size)
    }

    @Test
    fun `lines with no letters are dropped`() {
        val block = RecognizedBlock(listOf(line("...", 100.0, 100.0, 60.0, 40.0), line("!!", 100.0, 150.0, 60.0, 40.0)))
        assertTrue(BubbleGrouper.group(page(listOf(block))).isEmpty())
    }

    @Test
    fun `tiny lettering is not worth translating`() {
        val block = RecognizedBlock(listOf(line("tiny text", 100.0, 100.0, 40.0, 4.0)))
        assertTrue(BubbleGrouper.group(page(listOf(block))).isEmpty())
    }

    @Test
    fun `a hyphenated break is put back together`() {
        val block = RecognizedBlock(listOf(line("an exam-", 100.0, 100.0, 200.0, 40.0), line("ple here", 100.0, 145.0, 200.0, 40.0)))
        assertEquals("an example here", BubbleGrouper.group(page(listOf(block))).single().text)
    }

    @Test
    fun `japanese lines join with nothing`() {
        val block = RecognizedBlock(listOf(line("こんにちは", 100.0, 100.0, 250.0, 50.0), line("世界です", 100.0, 155.0, 250.0, 50.0)))
        assertEquals("こんにちは世界です", BubbleGrouper.group(page(listOf(block), OcrScript.Japanese)).single().text)
    }

    @Test
    fun `a column of vertical text is vertical and reads right to left`() {
        val right = RecognizedLine("おはよう", TextRect(800.0, 100.0, 840.0, 300.0))
        val left = RecognizedLine("ございます", TextRect(750.0, 100.0, 790.0, 340.0))
        val bubble = BubbleGrouper.group(page(listOf(RecognizedBlock(listOf(left, right))), OcrScript.Japanese)).single()
        assertTrue(bubble.vertical)
        assertEquals("おはようございます", bubble.text)
    }

    @Test
    fun `bubbles read left to right and manga right to left`() {
        val a = RecognizedBlock(listOf(line("left bubble", 100.0, 100.0, 200.0, 40.0)))
        val b = RecognizedBlock(listOf(line("right bubble", 600.0, 110.0, 200.0, 40.0)))
        assertEquals(listOf("left bubble", "right bubble"), BubbleGrouper.group(page(listOf(a, b))).map { it.text })
        assertEquals(listOf("right bubble", "left bubble"), BubbleGrouper.group(page(listOf(a, b)), rtl = true).map { it.text })
    }

    @Test
    fun `rects are fractions of the page and the room holds the text`() {
        val block = RecognizedBlock(listOf(line("Hello", 100.0, 150.0, 200.0, 45.0)), room = TextRect(80.0, 120.0, 320.0, 220.0))
        val bubble = BubbleGrouper.group(page(listOf(block))).single()
        assertEquals(0.1, bubble.rect.left, 1e-9)
        assertEquals(0.1, bubble.rect.top, 1e-9)
        val room = bubble.room!!
        assertTrue(room.left <= bubble.rect.left && room.right >= bubble.rect.right)
    }
}
