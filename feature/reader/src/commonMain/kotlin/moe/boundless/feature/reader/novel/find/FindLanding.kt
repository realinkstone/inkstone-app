package moe.boundless.feature.reader.novel.find

import moe.boundless.core.model.reader.novel.ProseAnchor
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.core.model.reader.novel.ProseMatch

/**
 * Where the viewport goes to show a hit of Find in Chapter. A landing is a share of the chapter's characters, which the renderer
 * turns back into a place with `ProseDocument.anchorAt` (it truncates to a whole character). The share of a place is nudged half
 * a character forward so that truncation lands on the hit's own first character: without it a rounding error could land one
 * character early, and for a hit at the start of a paragraph that opens a page that is the page before. Pure.
 */
internal object FindLanding {
    private const val HALF_CHARACTER = 0.5

    /** The share of the characters of [paragraphs] to land on to show [match]. */
    fun fractionOf(
        paragraphs: List<String>,
        match: ProseMatch,
    ): Double {
        val document = ProseDocument(paragraphs)
        if (document.length == 0) return 0.0
        val share = document.fractionOf(ProseAnchor(match.paragraph, match.start))
        return (share + HALF_CHARACTER / document.length).coerceIn(0.0, 1.0)
    }
}
