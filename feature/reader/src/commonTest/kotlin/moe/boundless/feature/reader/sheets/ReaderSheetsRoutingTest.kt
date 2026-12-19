package moe.boundless.feature.reader.sheets

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.feature.reader.FAILURE
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderDestination
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderProgress
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.comicPages
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

private fun SheetsRig.pageActionsOpen(page: Int = 3) =
    onLane {
        host.update { it.copy(sheet = ReaderSheet.PageActions(chapterId, page)) }
    }

/** The dialogs and requests of the sheets controller: jump to page, page actions, quick settings, other screens. */
class ReaderSheetsRoutingTest {
    @Test
    fun `the start label opens the jump dialog with the page count and the page being read`() =
        runSheetsTest(settings = PAGED) {
            script.fallback = { comicPages(10) }
            start()
            progressIs(ReaderProgress(fraction = 3.0 / 9, page = 3, pageCount = 10, cellCount = 10))

            send(ReaderEvent.OpenJumpToPage)

            assertEquals(ReaderSheet.JumpToPage(pageCount = 10, current = 3), state.sheet)
        }

    @Test
    fun `the jump to page floating button opens the same dialog`() =
        runSheetsTest(settings = PAGED) {
            script.fallback = { comicPages(10) }
            start()
            progressIs(ReaderProgress(fraction = 3.0 / 9, page = 3, pageCount = 10, cellCount = 10))
            send(ReaderEvent.OpenJumpToPage)
            val fromLabel = state.sheet
            send(ReaderEvent.CloseSheet)

            send(ReaderEvent.RunFloating(ReaderFloatingButton.JumpToPage))

            assertEquals(fromLabel, state.sheet)
        }

    @Test
    fun `the page the dialog picks is left to the comic input`() =
        runSheetsTest(settings = PAGED) {
            script.fallback = { comicPages(10) }
            start()
            send(ReaderEvent.OpenJumpToPage)

            send(ReaderEvent.JumpToPage(7))

            assertEquals(ReaderCommand.ShowPage("c2", 7), state.command?.command)
            assertNull(state.sheet)
        }

    @Test
    fun `the dialog starts on the first page before the reader has reported one`() =
        runSheetsTest(settings = PAGED) {
            script.fallback = { comicPages(10) }
            start()

            send(ReaderEvent.OpenJumpToPage)

            assertEquals(ReaderSheet.JumpToPage(10, 0), state.sheet)
        }

    @Test
    fun `the dialog starts inside the chapter whatever page was reported`() =
        runSheetsTest(settings = PAGED) {
            script.fallback = { comicPages(10) }
            start()
            progressIs(ReaderProgress(fraction = 1.0, page = 40, pageCount = 10, cellCount = 10))

            send(ReaderEvent.OpenJumpToPage)

            assertEquals(ReaderSheet.JumpToPage(10, 9), state.sheet)
        }

    @Test
    fun `the dialog starts where an unplaced landing is about to put the viewport`() =
        runSheetsTest(settings = PAGED) {
            script.fallback = { comicPages(10) }
            start()
            send(ReaderEvent.OpenChapterOf("c4", page = 6))

            send(ReaderEvent.OpenJumpToPage)

            assertEquals(ReaderSheet.JumpToPage(10, 6), state.sheet)
        }

    @Test
    fun `a long strip has no jump dialog`() =
        runSheetsTest(settings = STRIP) {
            script.fallback = { comicPages(10) }
            start()

            send(ReaderEvent.OpenJumpToPage)
            send(ReaderEvent.RunFloating(ReaderFloatingButton.JumpToPage))

            assertNull(state.sheet)
        }

    @Test
    fun `a chapter of one page has no jump dialog`() =
        runSheetsTest(settings = PAGED) {
            script.fallback = { comicPages(1) }
            start()

            send(ReaderEvent.OpenJumpToPage)
            send(ReaderEvent.RunFloating(ReaderFloatingButton.JumpToPage))

            assertNull(state.sheet)
        }

    @Test
    fun `a novel has no jump dialog`() =
        runSheetsTest(settings = PAGED, novel = true) {
            start()

            send(ReaderEvent.OpenJumpToPage)

            assertNull(state.sheet)
        }

    @Test
    fun `no jump dialog opens while the chapter is loading`() =
        runSheetsTest(settings = PAGED) {
            script.held += "c2"
            start()

            send(ReaderEvent.OpenJumpToPage)

            assertNull(state.sheet)
            assertEquals(ReaderBody.Loading, state.body)
        }

    @Test
    fun `reader settings opens the quick sheet`() =
        runSheetsTest(settings = PAGED) {
            start()

            send(ReaderEvent.RunFloating(ReaderFloatingButton.ReaderSettings))

            assertEquals(ReaderSheet.QuickSettings, state.sheet)
        }

    @Test
    fun `the top bar opens the quick sheet of either reader`() {
        runSheetsTest(settings = PAGED) {
            start()
            send(ReaderEvent.OpenQuickSettings)
            assertEquals(ReaderSheet.QuickSettings, state.sheet)
        }
        runSheetsTest(settings = PAGED, novel = true) {
            start()
            send(ReaderEvent.OpenQuickSettings)
            assertEquals(ReaderSheet.QuickSettings, state.sheet)
        }
    }

    @Test
    fun `the quick sheet does not open before the reader is open`() =
        runSheetsTest(settings = PAGED) {
            fixture.client.chaptersHandler = { Outcome.Failure(FAILURE) }
            start()

            send(ReaderEvent.OpenQuickSettings)

            assertNull(state.sheet)
        }

    @Test
    fun `the other floating buttons are left to the comic input`() =
        runSheetsTest(settings = PAGED) {
            start()

            send(ReaderEvent.RunFloating(ReaderFloatingButton.SharePage))
            send(ReaderEvent.RunFloating(ReaderFloatingButton.DownloadChapter))

            assertNull(state.sheet)
        }

    @Test
    fun `one sheet is open at a time`() =
        runSheetsTest(settings = PAGED) {
            script.fallback = { comicPages(10) }
            start()
            openChapters()

            send(ReaderEvent.OpenQuickSettings)
            assertIs<ReaderSheet.Chapters>(state.sheet)
            send(ReaderEvent.OpenJumpToPage)
            assertIs<ReaderSheet.Chapters>(state.sheet)
            send(ReaderEvent.RunFloating(ReaderFloatingButton.ReaderSettings))
            assertIs<ReaderSheet.Chapters>(state.sheet)

            send(ReaderEvent.CloseSheet)
            send(ReaderEvent.OpenQuickSettings)
            assertEquals(ReaderSheet.QuickSettings, state.sheet)
            send(ReaderEvent.OpenChapterSheet)
            assertEquals(ReaderSheet.QuickSettings, state.sheet)
            send(ReaderEvent.OpenJumpToPage)
            assertEquals(ReaderSheet.QuickSettings, state.sheet)
        }

    @Test
    fun `a chapter sheet that did not open yet does not open twice`() =
        runSheetsTest(settings = PAGED) {
            start()

            fixture.send(ReaderEvent.OpenChapterSheet)
            fixture.send(ReaderEvent.OpenChapterSheet)
            settle()

            assertIs<ReaderSheet.Chapters>(state.sheet)
        }

    @Test
    fun `the page actions give way to the jump dialog`() =
        runSheetsTest(settings = PAGED) {
            script.fallback = { comicPages(10) }
            start()
            pageActionsOpen(page = 3)

            send(ReaderEvent.OpenJumpToPage)

            assertIs<ReaderSheet.JumpToPage>(state.sheet)
        }

    @Test
    fun `the page actions do not give way to anything else`() =
        runSheetsTest(settings = PAGED) {
            start()
            pageActionsOpen()

            send(ReaderEvent.OpenChapterSheet)
            send(ReaderEvent.OpenQuickSettings)

            assertIs<ReaderSheet.PageActions>(state.sheet)
        }

    @Test
    fun `reload chapter loads the chapter again past the cache and closes the page actions`() =
        runSheetsTest(settings = PAGED) {
            start()
            val loads = script.callsFor("c2").size
            pageActionsOpen()

            send(ReaderEvent.ReloadChapter)

            assertNull(state.sheet)
            assertEquals(loads + 1, script.callsFor("c2").size)
            assertEquals(true, script.callsFor("c2").last().bypassCache)
            assertIs<ReaderBody.Comic>(state.body)
        }

    @Test
    fun `the find bar of a novel gives way to a sheet`() =
        runSheetsTest(settings = PAGED, novel = true) {
            start()
            send(ReaderEvent.OpenFind)
            assertIs<ReaderSheet.Find>(state.sheet)

            send(ReaderEvent.OpenChapterSheet)

            assertIs<ReaderSheet.Chapters>(state.sheet)
        }

    @Test
    fun `the reading settings screen of the comics opens and the sheet goes`() =
        runSheetsTest(settings = PAGED) {
            start()
            send(ReaderEvent.OpenQuickSettings)

            send(ReaderEvent.OpenReadingSettings)

            assertNull(state.sheet)
            assertEquals(ReaderDestination.ReadingSettings(ReadingSettingsKind.Comics), state.navRequest?.destination)
        }

    @Test
    fun `the reading settings screen of a novel is the novel one`() =
        runSheetsTest(settings = PAGED, novel = true) {
            start()
            send(ReaderEvent.OpenQuickSettings)

            send(ReaderEvent.OpenReadingSettings)

            assertEquals(ReaderDestination.ReadingSettings(ReadingSettingsKind.Novels), state.navRequest?.destination)
        }

    @Test
    fun `no settings screen is asked for before the reader is open`() =
        runSheetsTest(settings = PAGED) {
            fixture.client.chaptersHandler = { Outcome.Failure(FAILURE) }
            start()

            send(ReaderEvent.OpenReadingSettings)

            assertNull(state.navRequest)
        }

    @Test
    fun `the comments of the chapter on screen are asked for and the sheet goes`() =
        runSheetsTest(settings = PAGED) {
            start()
            send(ReaderEvent.OpenChapterOf("c4"))
            openChapters()

            send(ReaderEvent.OpenComments)

            assertNull(state.sheet)
            assertEquals(ReaderDestination.OpenComments(ChapterRef(SERIES, "c4")), state.navRequest?.destination)
        }

    @Test
    fun `a navigation request is handed back by its id`() =
        runSheetsTest(settings = PAGED) {
            start()
            send(ReaderEvent.OpenComments)
            val id = state.navRequest?.id ?: error("no request")

            send(ReaderEvent.NavHandled(id))

            assertNull(state.navRequest)
        }

    @Test
    fun `closing a sheet clears whichever one is open`() =
        runSheetsTest(settings = PAGED) {
            script.fallback = { comicPages(10) }
            start()

            send(ReaderEvent.OpenQuickSettings)
            send(ReaderEvent.CloseSheet)
            assertNull(state.sheet)

            send(ReaderEvent.OpenJumpToPage)
            send(ReaderEvent.CloseSheet)
            assertNull(state.sheet)

            pageActionsOpen()
            send(ReaderEvent.CloseSheet)
            assertNull(state.sheet)

            openChapters()
            send(ReaderEvent.CloseSheet)
            assertNull(state.sheet)
        }

    @Test
    fun `closing when nothing is open changes nothing`() =
        runSheetsTest(settings = PAGED) {
            start()
            val before = state

            send(ReaderEvent.CloseSheet)

            assertEquals(before, state)
        }
}
