package moe.boundless.feature.reader.novel.marks

import moe.boundless.core.model.reader.novel.ProseAnchor
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.feature.reader.ReaderProgress

/**
 * Where the top of the page is, for a bookmark. The renderer reports the first visible place and the holder keeps only its share
 * of the characters (`ReaderProgress.fraction`), which `ProseDocument` turns back into the paragraph and the offset. Text that
 * fits one screen or one page reads as 1 (`ViewportProgress.novel`), and the top of such a page is the start of the text: a
 * scrolling or paged chapter never has its first visible character as the last one. Pure.
 */
internal object PageTop {
    // The share of a place is nudged half a character forward so that the truncation of `anchorAt` lands on the place itself and
    // not on the character before it when a division rounds down.
    private const val HALF_CHARACTER = 0.5

    fun of(
        paragraphs: List<String>,
        progress: ReaderProgress,
    ): ProseAnchor {
        val document = ProseDocument(paragraphs)
        if (document.length == 0 || progress.fraction >= 1.0) return ProseAnchor(0, 0)
        return document.anchorAt(progress.fraction + HALF_CHARACTER / document.length)
    }
}
