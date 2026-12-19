package moe.boundless.kmp.series.page

import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.ScreenError
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.TitleDetails
import moe.boundless.feature.series.ChapterListState
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.feature.series.SeriesLibraryState
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.SeriesUiState
import moe.boundless.kmp.R
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The heart, the overflow menu and the two confirmed edits of the series page (design section 5.4). */
class SeriesLibraryRulesTest {
    private val saved = SeriesLibraryState(inLibrary = true)
    private val unsaved = SeriesLibraryState(inLibrary = false)
    private val busy = SeriesLibraryState(inLibrary = false, isBusy = true)

    // The heart

    @Test
    fun `a ready page that is not saved shows an empty heart that adds`() {
        val heart = heartModel(SeriesPhase.Ready, unsaved)
        assertTrue(heart.visible)
        assertFalse(heart.checked)
        assertTrue(heart.enabled)
        assertFalse(heart.busy)
        assertEquals(R.string.series_heart_add, heart.descriptionRes)
    }

    @Test
    fun `a saved title shows a checked heart that removes`() {
        val heart = heartModel(SeriesPhase.Ready, saved)
        assertTrue(heart.checked)
        assertTrue(heart.enabled)
        assertEquals(R.string.series_heart_remove, heart.descriptionRes)
    }

    @Test
    fun `a save or a removal under way disables the heart and shows progress`() {
        val saving = heartModel(SeriesPhase.Ready, busy)
        assertTrue(saving.busy)
        assertFalse(saving.enabled)
        assertEquals(R.string.series_heart_busy, saving.descriptionRes)
        val removing = heartModel(SeriesPhase.Ready, SeriesLibraryState(inLibrary = true, isBusy = true))
        assertTrue(removing.busy)
        assertTrue(removing.checked)
        assertFalse(removing.enabled)
        assertEquals(R.string.series_heart_busy, removing.descriptionRes)
    }

    @Test
    fun `a page that cannot save shows no heart unless the title is saved`() {
        for (phase in listOf(SeriesPhase.Loading, SeriesPhase.Failed, SeriesPhase.Blocked, SeriesPhase.SourceUnavailable)) {
            assertFalse(heartModel(phase, unsaved).visible, "$phase")
        }
    }

    @Test
    fun `a saved title can be removed from every phase`() {
        for (phase in SeriesPhase.entries) {
            val heart = heartModel(phase, saved)
            assertTrue(heart.visible, "$phase")
            assertTrue(heart.checked, "$phase")
        }
    }

    // The overflow menu

    private fun readyState(
        library: SeriesLibraryState = saved,
        total: Int = 12,
    ) = SeriesUiState(phase = SeriesPhase.Ready, chapters = ChapterListState(total = total), library = library)

    private val header =
        SeriesHeader(
            title = "A Series",
            cover = null,
            coverBlurred = false,
            author = null,
            synopsis = null,
            tags = emptyList(),
            status = MangaStatus.Unknown,
            publisher = null,
            rating = null,
            communityRating = null,
            sourceName = "Alpha",
            medium = SourceMedium.Comics,
        )

    private fun body(state: SeriesUiState) = seriesBody(state.copy(header = header))

    @Test
    fun `the menu lists categories, mark all read, mark all unread, edit details, cover, then export, migrate and sources`() {
        assertEquals(
            listOf(
                SeriesMenuAction.Categories,
                SeriesMenuAction.MarkAllRead,
                SeriesMenuAction.MarkAllUnread,
                SeriesMenuAction.EditDetails,
                SeriesMenuAction.Cover,
                SeriesMenuAction.Export,
                SeriesMenuAction.Migrate,
                SeriesMenuAction.Sources,
            ),
            SeriesMenuAction.entries.toList(),
        )
    }

    @Test
    fun `edit details needs the details of the title and the cover sheet is always there`() {
        val ready = readyState()
        val withDetails = ready.copy(details = TitleDetails("A", "", null, listOf(ContentRating.Mature)))

        assertEquals(false, seriesMenuModel(ready, body(ready)).enabled(SeriesMenuAction.EditDetails))
        assertEquals(true, seriesMenuModel(withDetails, body(withDetails)).enabled(SeriesMenuAction.EditDetails))
        assertEquals(true, seriesMenuModel(ready, body(ready)).enabled(SeriesMenuAction.Cover))
        assertEquals(null, SeriesMenuAction.EditDetails.bulk())
        assertEquals(null, SeriesMenuAction.Cover.bulk())
    }

    @Test
    fun `sources can be opened only when the title has some`() {
        val state = SeriesUiState(phase = SeriesPhase.Ready)

        assertEquals(false, seriesMenuModel(state, SeriesBody.Loading, hasSources = false).enabled(SeriesMenuAction.Sources))
        assertEquals(true, seriesMenuModel(state, SeriesBody.Loading, hasSources = true).enabled(SeriesMenuAction.Sources))
    }

    @Test
    fun `the menu shows on a ready page only`() {
        val state = readyState()
        assertTrue(seriesMenuModel(state, body(state)).visible)
        for (other in listOf(SeriesBody.Loading, SeriesBody.Blocked, SeriesBody.SourceUnavailable, SeriesBody.Failed(null))) {
            assertFalse(seriesMenuModel(state, other).visible, "$other")
        }
    }

    @Test
    fun `categories needs a saved title`() {
        val unsavedState = readyState(library = unsaved)
        assertFalse(seriesMenuModel(unsavedState, body(unsavedState)).enabled(SeriesMenuAction.Categories))
        val savedState = readyState(library = saved)
        assertTrue(seriesMenuModel(savedState, body(savedState)).enabled(SeriesMenuAction.Categories))
    }

    @Test
    fun `categories waits while a save or a removal runs`() {
        val state = readyState(library = SeriesLibraryState(inLibrary = true, isBusy = true))
        assertFalse(seriesMenuModel(state, body(state)).enabled(SeriesMenuAction.Categories))
    }

    @Test
    fun `the bulk edits need chapters the source listed`() {
        val none = readyState(total = 0)
        val some = readyState(total = 3)
        for (action in listOf(SeriesMenuAction.MarkAllRead, SeriesMenuAction.MarkAllUnread)) {
            assertFalse(seriesMenuModel(none, body(none)).enabled(action), "$action")
            assertTrue(seriesMenuModel(some, body(some)).enabled(action), "$action")
        }
    }

    @Test
    fun `the bulk edits work for a title that is not saved`() {
        val state = readyState(library = unsaved)
        val menu = seriesMenuModel(state, body(state))
        assertTrue(menu.enabled(SeriesMenuAction.MarkAllRead))
        assertTrue(menu.enabled(SeriesMenuAction.MarkAllUnread))
    }

    @Test
    fun `categories opens the sheet and the bulk items ask for a confirmation`() {
        assertNull(SeriesMenuAction.Categories.bulk())
        assertEquals(BulkMark.Read, SeriesMenuAction.MarkAllRead.bulk())
        assertEquals(BulkMark.Unread, SeriesMenuAction.MarkAllUnread.bulk())
    }

    @Test
    fun `a confirmed bulk edit sends its own event`() {
        assertEquals(SeriesEvent.MarkAllRead, BulkMark.Read.event())
        assertEquals(SeriesEvent.MarkAllUnread, BulkMark.Unread.event())
    }

    @Test
    fun `the two confirmations say different things`() {
        assertNotEquals(BulkMark.Read.titleRes, BulkMark.Unread.titleRes)
        assertNotEquals(BulkMark.Read.messageRes, BulkMark.Unread.messageRes)
        assertNotEquals(BulkMark.Read.confirmRes, BulkMark.Unread.confirmRes)
    }

    // The actions

    @Test
    fun `the library actions send their own events`() {
        val sent = mutableListOf<SeriesEvent>()
        val actions = SeriesActions { sent += it }
        actions.toggleLibrary()
        actions.markAllRead()
        actions.markAllUnread()
        actions.chooseChapter("c9")
        actions.dismissChapterChoices()
        assertEquals(
            listOf(
                SeriesEvent.ToggleLibrary,
                SeriesEvent.MarkAllRead,
                SeriesEvent.MarkAllUnread,
                SeriesEvent.ChooseChapter("c9"),
                SeriesEvent.DismissChapterChoices,
            ),
            sent,
        )
    }

    @Test
    fun `a failed chapter list does not hide the heart of a ready page`() {
        val failure = ScreenError("Could not reach the server.", ErrorKind.Network)
        val state = readyState().copy(chapters = ChapterListState(error = failure))
        assertTrue(heartModel(state.phase, state.library).visible)
    }
}
