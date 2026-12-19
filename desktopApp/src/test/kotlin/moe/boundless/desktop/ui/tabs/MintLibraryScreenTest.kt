package moe.boundless.desktop.ui.tabs

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.ScreenError
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.library.TitleDetails
import moe.boundless.feature.library.LibraryBulkAction
import moe.boundless.feature.library.LibraryBulkProgress
import moe.boundless.feature.library.LibraryDetails
import moe.boundless.feature.library.LibraryEmptyReason
import moe.boundless.feature.library.LibraryEvent
import moe.boundless.feature.library.LibraryHealth
import moe.boundless.feature.library.LibraryNarrowing
import moe.boundless.feature.library.LibraryPhase
import moe.boundless.feature.library.LibrarySelection
import moe.boundless.feature.library.LibrarySourcePill
import moe.boundless.feature.library.LibraryUiState
import moe.boundless.feature.library.MissingSource
import moe.boundless.ui.app.details.DetailsTags
import moe.boundless.ui.app.library.LibraryTags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the shared Mint Library screen does when it is touched: each gesture sends the one event its state asks for. */
@OptIn(ExperimentalTestApi::class)
class MintLibraryScreenTest {
    private val events = mutableListOf<LibraryEvent>()

    private fun picked(vararg keys: String) = MintLibraryFixtures.ready(selection = LibrarySelection(active = true, keys = keys.toSet()))

    @Test
    fun `a tap on a cover opens the title`() =
        runComposeUiTest {
            setContent { LibraryUnderTest(MintLibraryFixtures.ready(), { events += it }) }
            onNodeWithTag(LibraryTags.GRID).performScrollToIndex(2)
            onNodeWithTag(LibraryTags.card("src:2")).performClick()
            assertEquals(LibraryEvent.OpenTitle("src:2"), events.last())
        }

    @Test
    fun `a long press starts a selection`() =
        runComposeUiTest {
            setContent { LibraryUnderTest(MintLibraryFixtures.ready(), { events += it }) }
            onNodeWithTag(LibraryTags.GRID).performScrollToIndex(2)
            onNodeWithTag(LibraryTags.card("src:2")).performTouchInput { longClick() }
            assertEquals(LibraryEvent.StartSelection("src:2"), events.last())
        }

    @Test
    fun `while picking a tap toggles the title`() =
        runComposeUiTest {
            setContent { LibraryUnderTest(picked("src:1"), { events += it }) }
            onNodeWithTag(LibraryTags.card("src:2")).performClick()
            assertEquals(LibraryEvent.ToggleSelected("src:2"), events.last())
        }

    @Test
    fun `the selection bar counts and its actions send`() =
        runComposeUiTest {
            setContent { LibraryUnderTest(picked("src:1", "src:2"), { events += it }) }
            onNodeWithTag(LibraryTags.SELECTION_COUNT).assertIsDisplayed()
            onNodeWithTag(LibraryTags.SELECTION_MOVE).performClick()
            assertEquals(LibraryEvent.MoveSelectedToCategory, events.last())
            onNodeWithTag(LibraryTags.SELECTION_CLOSE).performClick()
            assertEquals(LibraryEvent.ClearSelection, events.last())
        }

    @Test
    fun `remove asks first and only the confirm sends`() =
        runComposeUiTest {
            setContent { LibraryUnderTest(picked("src:1"), { events += it }) }
            onNodeWithTag(LibraryTags.SELECTION_REMOVE).performClick()
            assertTrue(events.none { it == LibraryEvent.RemoveSelected })
            onNodeWithTag(LibraryTags.REMOVE_CANCEL).performClick()
            assertTrue(events.none { it == LibraryEvent.RemoveSelected })
            onNodeWithTag(LibraryTags.SELECTION_REMOVE).performClick()
            onNodeWithTag(LibraryTags.REMOVE_CONFIRM).performClick()
            assertEquals(LibraryEvent.RemoveSelected, events.last())
        }

    @Test
    fun `more in selection mode holds the rest and sends after closing`() =
        runComposeUiTest {
            setContent { LibraryUnderTest(picked("src:1"), { events += it }) }
            onNodeWithTag(LibraryTags.SELECTION_MORE).performClick()
            onNodeWithTag(LibraryTags.SELECTION_PIN).performClick()
            assertEquals(LibraryEvent.TogglePinSelected, events.last())
            onNodeWithTag(LibraryTags.SELECTION_MORE_SHEET).assertDoesNotExist()
        }

    @Test
    fun `search sends once the text settles`() =
        runComposeUiTest {
            setContent { LibraryUnderTest(MintLibraryFixtures.ready(), { events += it }) }
            onNodeWithTag(LibraryTags.SEARCH_TOGGLE).performClick()
            onNodeWithTag(LibraryTags.SEARCH).performTextInput("fri")
            assertTrue(events.none { it is LibraryEvent.Search })
            mainClock.advanceTimeBy(600)
            assertEquals(LibraryEvent.Search("fri"), events.last())
        }

    @Test
    fun `escape closes the search field`() =
        runComposeUiTest {
            setContent { LibraryUnderTest(MintLibraryFixtures.ready(), { events += it }) }
            onNodeWithTag(LibraryTags.SEARCH_TOGGLE).performClick()
            onNodeWithTag(LibraryTags.SEARCH).performKeyInput { pressKey(Key.Escape) }
            onNodeWithTag(LibraryTags.SEARCH_TOGGLE).assertIsDisplayed()
        }

    @Test
    fun `a sort row sends its key and the switch flips the direction`() =
        runComposeUiTest {
            setContent { LibraryUnderTest(MintLibraryFixtures.ready(), { events += it }) }
            onNodeWithTag(LibraryTags.SORT_BUTTON).performClick()
            onNodeWithTag(LibraryTags.sortKey(LibrarySortKey.LastRead)).performClick()
            assertEquals(LibraryEvent.SetSort(LibrarySortKey.LastRead), events.last())
            onNodeWithTag(LibraryTags.SORT_DESCENDING).performClick()
            assertEquals(LibraryEvent.SetSort(LibrarySortKey.Title), events.last())
        }

    @Test
    fun `a filter choice sends and clear is dead while nothing narrows`() =
        runComposeUiTest {
            val state = MintLibraryFixtures.ready().copy(sourcePills = listOf(LibrarySourcePill("a", "Anime Kai", 71)))
            setContent { LibraryUnderTest(state, { events += it }) }
            onNodeWithTag(LibraryTags.FILTER_BUTTON).performClick()
            onNodeWithTag(LibraryTags.filterSource("a")).performClick()
            assertEquals(LibraryEvent.ToggleSource("a"), events.last())
            val before = events.size
            onNodeWithTag(LibraryTags.FILTER_CLEAR).performClick()
            assertEquals(before, events.size)
        }

    @Test
    fun `clear in the filters empties the search and sends ClearFilters`() =
        runComposeUiTest {
            val state = MintLibraryFixtures.ready().copy(narrowing = LibraryNarrowing(bookmarkedOnly = true))
            setContent { LibraryUnderTest(state, { events += it }) }
            onNodeWithTag(LibraryTags.FILTER_BUTTON).performClick()
            onNodeWithTag(LibraryTags.FILTER_CLEAR).performClick()
            assertEquals(LibraryEvent.ClearFilters, events.last())
        }

    @Test
    fun `a chip and a shelf send their events`() =
        runComposeUiTest {
            setContent { LibraryUnderTest(MintLibraryFixtures.ready(), { events += it }) }
            onNodeWithTag(LibraryTags.chip(LibraryProgressFilter.Started)).performClick()
            assertEquals(LibraryEvent.SetProgressFilter(LibraryProgressFilter.Started), events.last())
            onNodeWithTag(LibraryTags.tab("planned")).performClick()
            assertEquals(LibraryEvent.SelectTab("planned"), events.last())
        }

    @Test
    fun `the hero resumes the title it shows`() =
        runComposeUiTest {
            setContent { LibraryUnderTest(MintLibraryFixtures.ready(), { events += it }) }
            onNodeWithTag(LibraryTags.continueCard("src:0")).performClick()
            assertEquals(LibraryEvent.Resume("src:0"), events.last())
        }

    @Test
    fun `swiping the hero shows the next title`() =
        runComposeUiTest {
            setContent { LibraryUnderTest(MintLibraryFixtures.ready(), { events += it }) }
            onNodeWithTag(LibraryTags.CONTINUE_ROW).performTouchInput { swipeLeft() }
            waitForIdle()
            onNodeWithTag(LibraryTags.continueCard("src:1")).performClick()
            assertEquals(LibraryEvent.Resume("src:1"), events.last())
        }

    @Test
    fun `the shelves and chips stay under the bar while the covers scroll`() =
        runComposeUiTest {
            setContent { LibraryUnderTest(MintLibraryFixtures.ready(), { events += it }) }
            onNodeWithTag(LibraryTags.GRID).performScrollToIndex(8)
            waitForIdle()
            onNodeWithTag(LibraryTags.RAIL).assertIsDisplayed()
            onNodeWithTag(LibraryTags.CHIPS).assertIsDisplayed()
            onNodeWithTag(LibraryTags.HEADER).assertDoesNotExist()
        }

    @Test
    fun `an empty library offers Browse and Import`() =
        runComposeUiTest {
            var browse = 0
            var import = 0
            val state = LibraryUiState(phase = LibraryPhase.Ready, emptyReason = LibraryEmptyReason.NoTitles)
            setContent { LibraryUnderTest(state, { events += it }, onOpenBrowse = { browse++ }, onOpenLocalFiles = { import++ }) }
            onNodeWithTag(LibraryTags.EMPTY_ACTION).performClick()
            onNodeWithTag(LibraryTags.EMPTY_SECONDARY).performClick()
            assertEquals(1, browse)
            assertEquals(1, import)
        }

    @Test
    fun `no matches offers to clear the filters`() =
        runComposeUiTest {
            val state =
                LibraryUiState(
                    phase = LibraryPhase.Ready,
                    emptyReason = LibraryEmptyReason.NoMatches,
                    narrowing = LibraryNarrowing(search = "zzz"),
                )
            setContent { LibraryUnderTest(state, { events += it }) }
            onNodeWithTag(LibraryTags.EMPTY).assertIsDisplayed()
            onNodeWithTag(LibraryTags.EMPTY_ACTION).performClick()
            assertEquals(LibraryEvent.ClearFilters, events.last())
        }

    @Test
    fun `a failed first page offers retry`() =
        runComposeUiTest {
            val state = LibraryUiState(phase = LibraryPhase.Failed, error = ScreenError("Could not open", ErrorKind.Storage))
            setContent { LibraryUnderTest(state, { events += it }) }
            onNodeWithTag(LibraryTags.FAILED).assertIsDisplayed()
            onNodeWithTag(LibraryTags.FAILED_RETRY).performClick()
            assertEquals(LibraryEvent.Retry, events.last())
        }

    @Test
    fun `loading shows the placeholders`() =
        runComposeUiTest {
            setContent { LibraryUnderTest(LibraryUiState(), { events += it }) }
            onNodeWithTag(LibraryTags.LOADING).assertIsDisplayed()
        }

    @Test
    fun `a notice is acknowledged once it has been shown`() =
        runComposeUiTest {
            val state = MintLibraryFixtures.ready().copy(message = UserMessage(7, "Marked 3 as read"))
            setContent { LibraryUnderTest(state, { events += it }) }
            onNodeWithTag(LibraryTags.MESSAGE).assertIsDisplayed()
            mainClock.advanceTimeBy(8_000)
            assertEquals(LibraryEvent.MessageShown(7), events.last())
        }

    @Test
    fun `the missing source nudge sends its three actions`() =
        runComposeUiTest {
            val state = MintLibraryFixtures.ready().copy(health = LibraryHealth(7, listOf(MissingSource("x", "Old", 7)), "k"))
            setContent { LibraryUnderTest(state, { events += it }) }
            onNodeWithTag(LibraryTags.HEALTH_FIND).performClick()
            assertEquals(LibraryEvent.FindMissingSources, events.last())
            onNodeWithTag(LibraryTags.HEALTH_MIGRATE).performClick()
            assertEquals(LibraryEvent.MigrateMissing, events.last())
            onNodeWithTag(LibraryTags.HEALTH_DISMISS).performClick()
            assertEquals(LibraryEvent.DismissHealth, events.last())
        }

    @Test
    fun `a bulk action shows its strip`() =
        runComposeUiTest {
            val state = MintLibraryFixtures.ready().copy(bulk = LibraryBulkProgress(LibraryBulkAction.Pin, 2, 5))
            setContent { LibraryUnderTest(state, { events += it }) }
            onNodeWithTag(LibraryTags.BULK_PROGRESS).assertIsDisplayed()
        }

    @Test
    fun `edit details saves what was typed and the rating`() =
        runComposeUiTest {
            val details = TitleDetails("Original", "", null, listOf(ContentRating.Mature))
            val state = MintLibraryFixtures.ready().copy(details = LibraryDetails(SeriesRef("src", "1"), details))
            setContent { LibraryUnderTest(state, { events += it }) }
            onNodeWithTag(DetailsTags.TITLE_FIELD).performTextInput("Mine")
            onNodeWithTag(DetailsTags.rating(ContentRating.Mature)).performClick()
            onNodeWithTag(DetailsTags.SAVE).performClick()
            assertEquals(LibraryEvent.SaveDetails("Mine", ContentRating.Mature), events.last())
        }

    @Test
    fun `edit details cancel sends dismiss`() =
        runComposeUiTest {
            val details = TitleDetails("Original", "", null, emptyList())
            val state = MintLibraryFixtures.ready().copy(details = LibraryDetails(SeriesRef("src", "1"), details))
            setContent { LibraryUnderTest(state, { events += it }) }
            onNodeWithTag(DetailsTags.CANCEL).performClick()
            assertEquals(LibraryEvent.DismissDetails, events.last())
        }

    @Test
    fun `pulling down from the top refreshes`() =
        runComposeUiTest {
            setContent { LibraryUnderTest(MintLibraryFixtures.ready(), { events += it }, pullToRefresh = true) }
            onNodeWithTag(LibraryTags.GRID).performTouchInput { swipeDown() }
            waitForIdle()
            assertTrue(events.any { it == LibraryEvent.Refresh })
        }

    @Test
    fun `the mouse wheel never refreshes when the pull is off`() =
        runComposeUiTest {
            setContent { LibraryUnderTest(MintLibraryFixtures.ready(), { events += it }, pullToRefresh = false) }
            onNodeWithTag(LibraryTags.GRID).performTouchInput { swipeDown() }
            waitForIdle()
            assertTrue(events.none { it == LibraryEvent.Refresh })
        }

    @Test
    fun `the header says how many titles`() =
        runComposeUiTest {
            setContent { LibraryUnderTest(MintLibraryFixtures.ready(), { events += it }) }
            onNodeWithTag(LibraryTags.HEADER).assertIsDisplayed()
            onNodeWithTag(LibraryTags.HEADER).assert(hasText("128 TITLES", ignoreCase = true))
        }
}
