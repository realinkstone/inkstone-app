package moe.boundless.feature.reader.novel.marks

import moe.boundless.core.model.reader.novel.ExcerptCard
import moe.boundless.core.model.reader.novel.MarksArrangement
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.ShareCardRequest
import moe.boundless.feature.reader.session.ReaderHost

/**
 * Share as Card (ported from `ProseSelectionActions._shareAsCard`, `NovelMarkRowActions` and `showNovelExcerptSheet`). The editor
 * itself is the novel renderer's; this builds what it starts from and opens it as `ReaderSheet.ShareCard`.
 *
 * From a row of the marks sheet it carries that mark's quote, its colour as the accent and its chapter's label (nothing when the
 * sheet does not list the chapter; the Flutter row printed "Chapter unavailable" on the card). From the selection it carries the
 * selected slice of the paragraph, the label of the chapter on screen and the reader's mark colour. The words are cut by
 * `ExcerptCard.quote`, so both platforms print the same text, and nothing opens for a bookmark, for a quote that is blank once
 * cleaned or for no selection. The title is the novel's own, not only a saved novel's as in the Flutter sheet. Used on the lane only.
 */
internal class MarkShare(
    private val host: ReaderHost,
    private val selection: HeldSelection,
    private val sheet: MarksSheetFollower,
) {
    suspend fun share(markId: String?) {
        val request = (if (markId != null) ofMark(markId) else ofSelection()) ?: return
        sheet.stop()
        host.update { it.copy(sheet = ReaderSheet.ShareCard(request)) }
    }

    private suspend fun ofMark(markId: String): ShareCardRequest? {
        val mark = MarkLookup.find(host, markId) ?: return null
        if (!MarksArrangement.canShareCard(mark)) return null
        val quote = ExcerptCard.quote(listOf(mark.quote))
        if (quote.isEmpty()) return null
        val chapters =
            (host.current.sheet as? ReaderSheet.Marks)?.chapters
                ?: host.session?.ready?.let(MarksChapters::of)
                ?: emptyList()
        val label = MarksArrangement.chapterLabel(mark.chapterId, chapters).orEmpty()
        return ShareCardRequest(quote, titleOfNovel(), label, mark.color)
    }

    private fun ofSelection(): ShareCardRequest? {
        val chosen = selection.current() ?: return null
        val paragraph = chosen.paragraphs.getOrNull(chosen.paragraph) ?: return null
        val from = chosen.start.coerceIn(0, paragraph.length)
        val to = chosen.end.coerceIn(from, paragraph.length)
        val quote = ExcerptCard.quote(listOf(paragraph.substring(from, to)))
        if (quote.isEmpty()) return null
        selection.clear()
        return ShareCardRequest(
            quote,
            titleOfNovel(),
            host.current.chapter
                ?.label
                .orEmpty(),
            host.settings.novels.markColor,
        )
    }

    private fun titleOfNovel(): String =
        host.current.title
            ?.title
            .orEmpty()
}
