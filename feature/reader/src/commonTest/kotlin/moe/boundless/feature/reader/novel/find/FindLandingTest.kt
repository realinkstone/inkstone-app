package moe.boundless.feature.reader.novel.find

import moe.boundless.core.model.reader.novel.ProseAnchor
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.core.model.reader.novel.ProseMatch
import kotlin.test.Test
import kotlin.test.assertEquals

/** The share a hit lands on turns back into the place of the hit, down to the character. */
class FindLandingTest {
    private val paragraphs =
        listOf(
            "Opening paragraph that fills a line or two of a page.",
            "x",
            "Another one, with a hit near the start and the end.",
            "",
            "The last paragraph of the chapter ends here.",
        )

    @Test
    fun `every character of the text lands on itself`() {
        val document = ProseDocument(paragraphs)
        for (p in paragraphs.indices) {
            for (offset in 0 until paragraphs[p].length) {
                val share = FindLanding.fractionOf(paragraphs, ProseMatch(p, offset, offset + 1))
                assertEquals(ProseAnchor(p, offset), document.anchorAt(share), "paragraph $p offset $offset")
            }
        }
    }

    @Test
    fun `the start of a paragraph lands on that paragraph and not the end of the one before`() {
        val document = ProseDocument(paragraphs)

        val share = FindLanding.fractionOf(paragraphs, ProseMatch(2, 0, 7))

        assertEquals(ProseAnchor(2, 0), document.anchorAt(share))
    }

    @Test
    fun `the very last character lands inside the share range`() {
        val last = paragraphs.lastIndex
        val share = FindLanding.fractionOf(paragraphs, ProseMatch(last, paragraphs[last].length - 1, paragraphs[last].length))

        assertEquals(true, share in 0.0..1.0)
        assertEquals(ProseAnchor(last, paragraphs[last].length - 1), ProseDocument(paragraphs).anchorAt(share))
    }

    @Test
    fun `a long chapter keeps the character exact`() {
        val long = List(400) { i -> "Paragraph $i " + "word ".repeat(40 + i % 17) }
        val document = ProseDocument(long)
        for (p in long.indices step 7) {
            for (offset in listOf(0, 1, 13, long[p].length - 1)) {
                val share = FindLanding.fractionOf(long, ProseMatch(p, offset, offset + 1))
                assertEquals(ProseAnchor(p, offset), document.anchorAt(share), "paragraph $p offset $offset")
            }
        }
    }

    @Test
    fun `no text lands at the top`() {
        assertEquals(0.0, FindLanding.fractionOf(emptyList(), ProseMatch(0, 0, 1)))
    }
}
