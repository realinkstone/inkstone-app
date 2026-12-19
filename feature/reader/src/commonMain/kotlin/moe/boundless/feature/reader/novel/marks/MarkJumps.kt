package moe.boundless.feature.reader.novel.marks

import moe.boundless.core.model.reader.novel.MarkAnchors
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.MarkSpan
import moe.boundless.core.model.reader.novel.MarksArrangement
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.session.ReaderHost

/**
 * A tap on a row of the marks sheet (ported from `_jumpToMark`, `_revealMark` and `_runPendingReveal`). The mark is found in the
 * text again from what it stored (`MarkAnchors.locate`; a bookmark by its excerpt, `locateBookmark`) and the viewport lands on
 * it: in this chapter at once, in another one after the chapter has opened (`host.steps.open`). The sheet closes with the jump.
 * A mark whose chapter the sheet does not list jumps nowhere and the sheet stays, which is what a row reading "Chapter
 * unavailable" means. A chapter that did not open (a step already running, a load that failed) leaves the sheet where it is.
 * A mark whose text is no longer in the chapter says so once, and when its chapter was just opened the viewport lands where
 * the mark stood by its share of the chapter, as the Flutter reader opens it. Used on the lane only.
 */
internal class MarkJumps(
    private val host: ReaderHost,
    private val sheet: MarksSheetFollower,
) {
    suspend fun jump(markId: String) {
        val ready = host.session?.ready ?: return
        val mark = MarkLookup.find(host, markId) ?: return
        if (MarksArrangement.chapterLabel(mark.chapterId, MarksChapters.of(ready)) == null) return
        val here = (host.current.body as? ReaderBody.Novel)?.text
        if (here?.chapterId == mark.chapterId) {
            close()
            reveal(mark, here.paragraphs, opened = false)
            return
        }
        host.steps.open(mark.chapterId)
        // The lane ordered the steps and not this call: what is on screen now is what the open left.
        val text = (host.current.body as? ReaderBody.Novel)?.text ?: return
        if (text.chapterId != mark.chapterId) return
        close()
        reveal(mark, text.paragraphs, opened = true)
    }

    private fun close() {
        if (host.current.sheet is ReaderSheet.Marks) host.update { it.copy(sheet = null) }
        sheet.stop()
    }

    private fun reveal(
        mark: NovelMark,
        paragraphs: List<String>,
        opened: Boolean,
    ) {
        val span = spanOf(mark, paragraphs)
        if (span != null) {
            MarkLanding.land(host, MarkLanding.fractionOf(paragraphs, span.paragraph, span.start))
            return
        }
        if (opened) MarkLanding.land(host, mark.progress)
        host.message(MarkTexts.NOT_FOUND)
    }

    private fun spanOf(
        mark: NovelMark,
        paragraphs: List<String>,
    ): MarkSpan? =
        if (mark.kind ==
            MarkKind.Bookmark
        ) {
            MarkAnchors.locateBookmark(paragraphs, mark)
        } else {
            MarkAnchors.locate(paragraphs, mark)
        }
}
