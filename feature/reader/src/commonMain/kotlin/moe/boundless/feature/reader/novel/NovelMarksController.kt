package moe.boundless.feature.reader.novel

import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.novel.marks.HeldSelection
import moe.boundless.feature.reader.novel.marks.MarkBookmarks
import moe.boundless.feature.reader.novel.marks.MarkEditing
import moe.boundless.feature.reader.novel.marks.MarkJumps
import moe.boundless.feature.reader.novel.marks.MarkShare
import moe.boundless.feature.reader.novel.marks.MarkedText
import moe.boundless.feature.reader.novel.marks.MarksSheetFollower
import moe.boundless.feature.reader.novel.marks.SelectionOfferAnswers
import moe.boundless.feature.reader.novel.marks.SyncingProgress
import moe.boundless.feature.reader.novel.marks.SyncingSteps
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.session.ReaderController
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.session.ReaderSession

/**
 * Highlights, notes and bookmarks (design section 11.4): the held selection to a mark through `NovelMarks`, editing and removing,
 * the bookmark of the top of the page, the marks sheet and its state, jumping to a mark in this or another chapter, Share as
 * Card, and the answers to the selection offer (Turn On and Not Now). The Share as Card editor itself is the novel renderer's.
 *
 * It is offered every event after the session, the comic parts and the novel's, and answers only while the open reader is a novel.
 * `NovelText.marks` is kept current for the chapter on screen ([MarkedText]); the colour and style of a new mark come from the
 * novel settings, and marks are the reader's notes and not history, so incognito stops none of them. The work lives in `marks`
 * beside this file.
 *
 * A new body is built by the opener and the chapter stepper, which put no marks in it, and a viewport report is answered by the
 * novel controller before this one is offered it. So the session's `steps` and `progress` are wrapped (everything passes through)
 * to hear of a chapter change and of the first layout of a body, and the marks go in then, and before each event this hears.
 */
internal class NovelMarksController(
    private val host: ReaderHost,
) : ReaderController {
    private val text = MarkedText(host)
    private val selection = HeldSelection(host)
    private val sheet = MarksSheetFollower(host)
    private val editing = MarkEditing(host, selection)
    private val bookmarks = MarkBookmarks(host)
    private val jumps = MarkJumps(host, sheet)
    private val share = MarkShare(host, selection, sheet)
    private val offer = SelectionOfferAnswers(host)

    init {
        host.steps = SyncingSteps(host.steps, text::refresh)
        host.progress = SyncingProgress(host.progress, text::refresh)
    }

    override suspend fun handle(event: ReaderEvent): Boolean {
        if (host.current.kind != ReaderKind.Novel) return false
        text.refresh()
        return when (event) {
            is ReaderEvent.Selection -> answered { selection.hold(event) }

            ReaderEvent.AddHighlight -> answered { editing.highlight() }

            is ReaderEvent.AddNote -> answered { editing.note(event.text) }

            is ReaderEvent.EditMark -> answered { editing.edit(event) }

            is ReaderEvent.RemoveMark -> answered { editing.remove(event.markId) }

            ReaderEvent.ToggleBookmark -> answered { bookmarks.toggle() }

            ReaderEvent.OpenMarks -> answered { sheet.open() }

            is ReaderEvent.JumpToMark -> answered { jumps.jump(event.markId) }

            is ReaderEvent.ShareAsCard -> answered { share.share(event.markId) }

            ReaderEvent.AcceptSelectionOffer -> answered { offer.accept() }

            ReaderEvent.DeclineSelectionOffer -> answered { offer.decline() }

            // Every controller sees a sheet close; the sheets controller takes it away.
            ReaderEvent.CloseSheet -> unanswered { sheet.stop() }

            else -> false
        }
    }

    override suspend fun onOpened(session: ReaderSession) {
        selection.clear()
        sheet.stop()
        text.leave()
        if (session.ready.kind != ReaderKind.Novel) return
        // The body is not there yet, so the marks of the chapter that will be are read now and are ready when it comes.
        session.ready.list.chapters
            .getOrNull(session.index)
            ?.let { text.begin(it.id) }
    }

    override suspend fun onClosing() {
        sheet.stop()
        text.leave()
    }

    override suspend fun onDestroyed() {
        sheet.stop()
        text.leave()
    }

    // Runs [work] for an event this controller answers.
    private inline fun answered(work: () -> Unit): Boolean {
        work()
        return true
    }

    // Runs [work] for an event every controller sees: the answer stays false so the others get it.
    private inline fun unanswered(work: () -> Unit): Boolean {
        work()
        return false
    }
}
