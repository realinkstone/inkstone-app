package moe.boundless.feature.reader.novel.marks

import moe.boundless.core.model.reader.novel.ProseAnchor
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.session.ReaderHost

/**
 * Where the viewport goes to show a mark. A landing is a share of the chapter's characters, which the renderer turns back into a
 * place with `ProseDocument.anchorAt` (it truncates to a whole character), so the share of a place is nudged half a character
 * forward: without it a rounding error could land one character early, and for a mark at the start of a paragraph that is the
 * paragraph before. Pure, except [land].
 */
internal object MarkLanding {
    private const val HALF_CHARACTER = 0.5

    /** The share of the characters of [paragraphs] to land on to show [offset] of [paragraph]. */
    fun fractionOf(
        paragraphs: List<String>,
        paragraph: Int,
        offset: Int,
    ): Double {
        val document = ProseDocument(paragraphs)
        if (document.length == 0) return 0.0
        val share = document.fractionOf(ProseAnchor(paragraph, offset))
        return (share + HALF_CHARACTER / document.length).coerceIn(0.0, 1.0)
    }

    /** Puts the viewport of the novel on screen at [fraction] of its characters, once. A landing not placed yet is replaced. */
    fun land(
        host: ReaderHost,
        fraction: Double,
    ) {
        val chapterId = (host.current.body as? ReaderBody.Novel)?.text?.chapterId ?: return
        val landing = ReaderLanding(host.ids.next(), chapterId, page = null, fraction = fraction.coerceIn(0.0, 1.0))
        host.update { state ->
            val body = state.body as? ReaderBody.Novel ?: return@update state
            state.copy(body = ReaderBody.Novel(body.text.copy(landing = landing)))
        }
    }
}
