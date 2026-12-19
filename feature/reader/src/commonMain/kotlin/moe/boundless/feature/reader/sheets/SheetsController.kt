package moe.boundless.feature.reader.sheets

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.feature.reader.ReaderDestination
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.session.ReaderController
import moe.boundless.feature.reader.session.ReaderHost
import moe.boundless.feature.reader.session.ReaderSession
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.reader.sheets.chapters.ChapterSheet
import moe.boundless.feature.reader.sheets.chapters.SheetRules
import moe.boundless.feature.reader.sheets.pages.JumpToPageSheet
import moe.boundless.feature.reader.sheets.pages.PageActionsSheet

/**
 * The sheets in front of the reader (design 5.5 and 17.9): the chapter list with its search, Hide Read, Mark Read Up To Here and
 * the Pages tab, the jump to page dialog, the page actions, and the quick settings, the Reading settings and the comments, which
 * are only a sheet or a request for the navigation layer to open. One sheet is open at a time: a sheet does not open over another,
 * except over the Find bar, and the page actions give way to Jump To Page. A request to leave for another screen closes the sheet
 * first, because a sheet left in the state would stay in front of the screen that opens.
 *
 * It is offered every event last and answers the events of the sheets for both readers; the jump to page dialog is the comic's
 * alone. The page a dialog or the grid picks is `JumpToPage`, which the comic input answers, and the chapter a sheet picks is
 * `OpenChapterOf`, which this opens through `host.steps`. `CloseSheet` reaches every controller, and this one takes the sheet
 * away. Holding the controls open while a sheet shows is the view's `HoldChrome`. The work lives in `chapters` and `pages` beside
 * this file.
 */
internal class SheetsController(
    private val host: ReaderHost,
) : ReaderController {
    private val chapters = ChapterSheet(host)
    private val jump = JumpToPageSheet(host)
    private val actions = PageActionsSheet(host)

    override suspend fun handle(event: ReaderEvent): Boolean =
        when (event) {
            ReaderEvent.OpenChapterSheet -> answered { chapters.open() }

            is ReaderEvent.SheetQuery -> answered { chapters.search(event.text) }

            is ReaderEvent.SheetHideRead -> answered { chapters.hideRead(event.hide) }

            is ReaderEvent.SheetTab -> answered { chapters.showTab(event.tab) }

            is ReaderEvent.SheetStepPages -> answered { chapters.stepPages(event.forward) }

            ReaderEvent.SheetRetryPages -> answered { chapters.retryPages() }

            is ReaderEvent.SheetThumbSize -> answered { chapters.thumbSize(event.size) }

            is ReaderEvent.SheetThumbAspect -> answered { chapters.thumbAspect(event.aspect) }

            is ReaderEvent.MarkReadUpTo -> answered { chapters.markReadUpTo(event.chapterId) }

            is ReaderEvent.OpenChapterOf -> answered { openChapter(event) }

            ReaderEvent.ReloadChapter -> answered { actions.reload() }

            ReaderEvent.OpenJumpToPage -> answered { jump.open() }

            ReaderEvent.OpenQuickSettings -> answered { openQuickSettings() }

            ReaderEvent.OpenReadingSettings -> answered { openReadingSettings() }

            ReaderEvent.OpenTextReplace -> answered { openTextReplace() }

            ReaderEvent.OpenComments -> answered { openComments() }

            is ReaderEvent.RunFloating -> floating(event.button)

            // Every controller sees a sheet close; this one takes it away and the others still get the event.
            ReaderEvent.CloseSheet -> unanswered { close() }

            else -> false
        }

    override suspend fun onOpened(session: ReaderSession) {
        // The holder cleared the state when it began opening, and what was open belonged to the reader before.
        chapters.close()
    }

    override suspend fun onClosing() {
        chapters.close()
    }

    override suspend fun onDestroyed() {
        chapters.close()
    }

    // The sheet goes and the session opens the chapter: a jump claims nothing about the chapters it skips (design 8.4).
    private suspend fun openChapter(event: ReaderEvent.OpenChapterOf) {
        close()
        host.steps.open(event.chapterId, event.page)
    }

    private fun openQuickSettings() {
        if (host.current.phase != ReaderPhase.Ready || !SheetRules.mayOpen(host.current.sheet)) return
        host.update { it.copy(sheet = ReaderSheet.QuickSettings) }
    }

    // "All reading settings" of the quick sheet: the settings screen of the reader's kind opens over the reader, and the sheet goes.
    private fun openReadingSettings() {
        val kind = host.current.kind ?: return
        close()
        val settings = if (kind == ReaderKind.Novel) ReadingSettingsKind.Novels else ReadingSettingsKind.Comics
        host.navigate(ReaderDestination.ReadingSettings(settings))
    }

    // "Manage Rules" of the quick sheet: the Text Replacement page opens over the reader, and the sheet goes.
    private fun openTextReplace() {
        close()
        host.navigate(ReaderDestination.TextReplace)
    }

    private fun openComments() {
        val chapterId = host.current.chapter?.id ?: return
        close()
        host.navigate(ReaderDestination.OpenComments(ChapterRef(host.chapter.series, chapterId)))
    }

    // The two floating buttons that open a sheet. A comic input that saw another one answered it already; for a novel they never come.
    private fun floating(button: ReaderFloatingButton): Boolean =
        when (button) {
            ReaderFloatingButton.ReaderSettings -> {
                openQuickSettings()
                true
            }

            ReaderFloatingButton.JumpToPage -> {
                // A button that makes no sense now is swallowed, as the chrome would not have drawn it.
                if (host.current.kind == ReaderKind.Comic) jump.open()
                host.current.kind == ReaderKind.Comic
            }

            else -> {
                false
            }
        }

    private fun close() {
        chapters.close()
        if (host.current.sheet != null) host.update { it.copy(sheet = null) }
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
