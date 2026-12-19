package moe.boundless.feature.reader.novel.marks

import kotlinx.coroutines.flow.first
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.novel.MarkAnchors
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.core.model.reader.novel.ProseAnchor
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.core.model.reader.novel.ProseText
import moe.boundless.data.reader.NovelMarkDraft
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.session.ReaderHost

/**
 * The bookmark of the top of the page (ported from `_toggleBookmark` and `_bookmarkHere`). A bookmark stores an excerpt of the
 * text from the top of the page on, cut at a word (`MarkAnchors.bookmarkExcerpt`). The bookmark at the top of the page is the one
 * of this chapter whose excerpt is the page's and whose text is found in the page's paragraph (`locateBookmark`, which
 * follows the text and not the paragraph index it was saved with), so a second press removes it and a press on any other page
 * adds one. Both say what they did in a toast, as the Flutter reader's snackbar does. Used on the lane only.
 */
internal class MarkBookmarks(
    private val host: ReaderHost,
) {
    suspend fun toggle() {
        val text = (host.current.body as? ReaderBody.Novel)?.text ?: return
        val paragraphs = text.paragraphs
        val top = PageTop.of(paragraphs, host.current.progress)
        val excerpt = MarkAnchors.bookmarkExcerpt(paragraphs.getOrNull(top.paragraph) ?: return, top.offset)
        val chapter = ChapterRef(host.chapter.series, text.chapterId)
        // The store, not the state: the state's list is put in after the first layout and a press can come before it.
        val saved =
            host.services.marks
                .observeChapter(chapter)
                .first()
        // The lane ordered the steps, not this call: the reader may have moved on while the store answered.
        val now = (host.current.body as? ReaderBody.Novel)?.text
        if (now == null || now.chapterId != text.chapterId || now.paragraphs !== paragraphs) return
        val here = bookmarkAt(saved, paragraphs, top, excerpt)
        if (here != null) {
            when (val removed = host.services.marks.remove(here.id)) {
                is Outcome.Success -> host.toast(MarkTexts.BOOKMARK_REMOVED)
                is Outcome.Failure -> host.message(removed.error.message, isError = true)
            }
            return
        }
        val draft =
            NovelMarkDraft(
                chapterId = text.chapterId,
                quote = excerpt,
                paragraph = top.paragraph,
                progress = ProseDocument(paragraphs).fractionOf(ProseAnchor(top.paragraph, top.offset)),
                kind = MarkKind.Bookmark,
            )
        when (val added = host.services.marks.add(host.chapter.series, draft)) {
            is Outcome.Success -> host.toast(MarkTexts.BOOKMARK_ADDED)
            is Outcome.Failure -> host.message(added.error.message, isError = true)
        }
    }

    private fun bookmarkAt(
        marks: List<NovelMark>,
        paragraphs: List<String>,
        top: ProseAnchor,
        excerpt: String,
    ): NovelMark? =
        marks.firstOrNull { mark ->
            mark.kind == MarkKind.Bookmark &&
                ProseText.normalizeQuote(mark.quote) == excerpt &&
                MarkAnchors.locateBookmark(paragraphs, mark)?.paragraph == top.paragraph
        }
}
