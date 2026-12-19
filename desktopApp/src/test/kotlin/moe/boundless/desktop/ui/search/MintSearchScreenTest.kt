package moe.boundless.desktop.ui.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.core.model.search.SearchMatchScope
import moe.boundless.core.model.search.SearchSettings
import moe.boundless.feature.search.SearchEvent
import moe.boundless.ui.app.CardMenuEntry
import moe.boundless.ui.app.library.LibraryTags
import moe.boundless.ui.app.search.SearchTags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private val phone = Size(402f, 760f)
private val tall = Size(420f, 1600f)
private val wide = Size(1000f, 720f)

/** What the shared Mint Search screen does when it is touched: each gesture sends the one event its state asks for. */
@OptIn(ExperimentalTestApi::class)
class MintSearchScreenTest {
    private val events = mutableListOf<SearchEvent>()
    private val fixtures = MintSearchFixtures

    private fun words(text: String) = hasText(text, ignoreCase = true)

    // The field and the bar

    @Test
    fun `an idle tab invites the reader to type and names the sources it asks`() =
        runSkikoComposeUiTest(phone) {
            setContent { SearchUnderTest(fixtures.idle()) }
            onNodeWithText("Search across your sources", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Type a title or author to search Alpha Scans and Beta Reader at once.").assertIsDisplayed()
            onNodeWithText("Search Alpha Scans and Beta Reader").assertIsDisplayed()
            onNodeWithTag(SearchTags.REFRESH).assertIsNotEnabled()
        }

    @Test
    fun `past three sources the hint counts the rest`() =
        runSkikoComposeUiTest(phone) {
            val four = listOf(fixtures.alpha, fixtures.beta, fixtures.gamma, fixtures.alpha.copy(name = "Delta"))
            val many = fixtures.idle().copy(options = fixtures.options.copy(sources = four))
            setContent { SearchUnderTest(many) }
            onNodeWithText("Search Alpha Scans, Beta Reader, and 2 more").assertIsDisplayed()
        }

    @Test
    fun `typing tells the holder every change and the search key searches at once`() =
        runSkikoComposeUiTest(phone) {
            setContent { SearchUnderTest(fixtures.idle(), { events += it }) }
            onNodeWithTag(SearchTags.FIELD).performTextInput("tow")
            assertEquals(listOf<SearchEvent>(SearchEvent.QueryChanged("tow")), events)

            onNodeWithTag(SearchTags.FIELD).performImeAction()
            assertEquals(SearchEvent.Submit("tow"), events.last())
        }

    @Test
    fun `the cross empties the field and tells the holder`() =
        runSkikoComposeUiTest(phone) {
            setContent { SearchUnderTest(fixtures.idle(), { events += it }) }
            onNodeWithTag(SearchTags.FIELD_CLEAR).assertDoesNotExist()
            onNodeWithTag(SearchTags.FIELD).performTextInput("tow")
            onNodeWithTag(SearchTags.FIELD_CLEAR).performClick()
            assertEquals(SearchEvent.QueryChanged(""), events.last())
            onNodeWithTag(SearchTags.FIELD_CLEAR).assertDoesNotExist()
        }

    @Test
    fun `Escape empties a field that has text and does nothing to an empty one`() =
        runSkikoComposeUiTest(phone) {
            setContent { SearchUnderTest(fixtures.idle(), { events += it }) }
            onNodeWithTag(SearchTags.FIELD).performClick()
            onNodeWithTag(SearchTags.FIELD).performKeyInput { pressKey(Key.Escape) }
            assertTrue(events.isEmpty(), "an empty field has nothing to clear")

            onNodeWithTag(SearchTags.FIELD).performTextInput("tow")
            onNodeWithTag(SearchTags.FIELD).performKeyInput { pressKey(Key.Escape) }
            assertEquals(SearchEvent.QueryChanged(""), events.last())
            onNodeWithTag(SearchTags.FIELD_CLEAR).assertDoesNotExist()
        }

    @Test
    fun `a search another page asked for fills the field, again for the same words`() =
        runSkikoComposeUiTest(phone) {
            var state by mutableStateOf(fixtures.idle())
            setContent { SearchUnderTest(state, { events += it }) }

            state = state.copy(query = "Series 7", asked = 1)
            waitForIdle()
            onNodeWithTag(SearchTags.FIELD).assertTextContains("Series 7")

            onNodeWithTag(SearchTags.FIELD).performTextReplacement("x")
            waitForIdle()
            state = state.copy(asked = 2)
            waitForIdle()
            onNodeWithTag(SearchTags.FIELD).assertTextContains("Series 7")
        }

    @Test
    fun `refresh is off until a search is on screen and then asks every source again`() =
        runSkikoComposeUiTest(phone) {
            setContent { SearchUnderTest(fixtures.results(), { events += it }) }
            onNodeWithTag(SearchTags.REFRESH).performClick()
            assertEquals(listOf<SearchEvent>(SearchEvent.Refresh), events)
        }

    @Test
    fun `the options button carries a dot while an option narrows the search`() =
        runSkikoComposeUiTest(phone) {
            val title = SearchSettings(matchScope = SearchMatchScope.Title)
            val narrowed = fixtures.idle().copy(options = fixtures.options.copy(settings = title))
            setContent { SearchUnderTest(narrowed) }
            onNodeWithContentDescription("Search options, some are on").assertIsDisplayed()
        }

    @Test
    fun `the options button is plain while nothing narrows the search`() =
        runSkikoComposeUiTest(phone) {
            setContent { SearchUnderTest(fixtures.idle()) }
            onNodeWithContentDescription("Search options").assertIsDisplayed()
        }

    // The saved searches

    @Test
    fun `the saved searches fill the idle tab and a tap runs one and puts its words in the field`() =
        runSkikoComposeUiTest(phone) {
            setContent { SearchUnderTest(fixtures.recent(), { events += it }) }
            onNodeWithTag(SearchTags.RECENT_PANEL).assertIsDisplayed()
            onNodeWithTag(SearchTags.recent(0)).assert(words("solo leveling"))

            onNodeWithTag(SearchTags.recent(1)).performClick()
            assertEquals(listOf<SearchEvent>(SearchEvent.Submit("tower of god")), events)
            onNodeWithTag(SearchTags.FIELD).assertTextContains("tower of god")
        }

    @Test
    fun `a saved search goes with its cross and all of them with Clear`() =
        runSkikoComposeUiTest(phone) {
            setContent { SearchUnderTest(fixtures.recent(), { events += it }) }
            onNodeWithTag(SearchTags.recentRemove(0)).performClick()
            onNodeWithTag(SearchTags.RECENT_CLEAR).performClick()
            assertEquals(listOf<SearchEvent>(SearchEvent.RemoveRecent("solo leveling"), SearchEvent.ClearRecent), events)
        }

    @Test
    fun `typing hides the saved searches`() =
        runSkikoComposeUiTest(phone) {
            setContent { SearchUnderTest(fixtures.recent()) }
            onNodeWithTag(SearchTags.FIELD).performTextInput("t")
            onNodeWithTag(SearchTags.RECENT_PANEL).assertDoesNotExist()
        }

    @Test
    fun `in a wide window the saved searches sit beside the invitation`() =
        runSkikoComposeUiTest(wide) {
            setContent { SearchUnderTest(fixtures.recent()) }
            onNodeWithTag(SearchTags.RECENT_PANEL).assertIsDisplayed()
            onNodeWithText("Search across your sources", ignoreCase = true).assertIsDisplayed()
        }

    // The wait

    @Test
    fun `the wait names the sources that are out and Cancel empties the field`() =
        runSkikoComposeUiTest(phone) {
            setContent { SearchUnderTest(fixtures.searching(), { events += it }) }
            onNodeWithTag(SearchTags.SEARCHING).assertIsDisplayed()
            onNodeWithText("Searching Alpha Scans, Beta Reader\u2026").assertIsDisplayed()

            onNodeWithTag(SearchTags.SEARCHING_CANCEL).performClick()
            assertEquals(listOf<SearchEvent>(SearchEvent.QueryChanged("")), events)
            onNodeWithTag(SearchTags.SEARCHING).assertDoesNotExist()
            onNodeWithText("Search across your sources", ignoreCase = true).assertIsDisplayed()
        }

    // The results

    @Test
    fun `results are a block for each source with its count and a cover for each title`() =
        runSkikoComposeUiTest(tall) {
            setContent { SearchUnderTest(fixtures.results()) }
            onNodeWithTag(SearchTags.SUMMARY).assert(words("9 results from 2 sources"))
            onNodeWithTag(SearchTags.section("alpha")).assert(hasText("Alpha Scans")).assert(words("6 results"))
            onNodeWithTag(SearchTags.section("beta")).assert(hasText("Beta Reader")).assert(words("3 results"))
            for (title in listOf("The Tower Beyond", "Quiet Harbor", "Dandadan", "Tower of Glass", "Orbit Seven")) {
                onNodeWithText(title).assertIsDisplayed()
            }
            onNodeWithTag(SearchTags.card("alpha", "a0")).assert(words("12 chapters"))
            onNodeWithTag(SearchTags.card("alpha", "a2")).assert(words("1 chapter"))
        }

    @Test
    fun `a tap on a cover opens the title and on a hidden one shows it first and on a header opens the source`() =
        runSkikoComposeUiTest(tall) {
            setContent { SearchUnderTest(fixtures.results(), { events += it }) }
            onNodeWithTag(SearchTags.card("alpha", "a0")).performClick()
            onNodeWithTag(SearchTags.card("beta", "b1")).performClick()
            onNodeWithTag(SearchTags.section("beta")).performClick()
            assertEquals(
                listOf<SearchEvent>(
                    SearchEvent.OpenTitle("alpha", "a0"),
                    SearchEvent.RevealCover("beta", "b1"),
                    SearchEvent.OpenSource("beta"),
                ),
                events,
            )
        }

    @Test
    fun `a title the reader saved wears the In library mark and the others do not`() =
        runSkikoComposeUiTest(tall) {
            setContent { SearchUnderTest(fixtures.oneCard(saved = true)) }
            onNodeWithTag(SearchTags.card("alpha", "a0")).assert(words("In library"))
        }

    @Test
    fun `a title that is not saved has no mark`() =
        runSkikoComposeUiTest(tall) {
            setContent { SearchUnderTest(fixtures.oneCard(saved = false)) }
            onNodeWithTag(SearchTags.card("alpha", "a0")).assert(!words("In library"))
        }

    @Test
    fun `a source that answered with nothing has a header that says so`() =
        runSkikoComposeUiTest(tall) {
            val none = fixtures.section("beta", "Beta Reader", emptyList())
            val empty = fixtures.partial().copy(sections = listOf(fixtures.alphaSection, none))
            setContent { SearchUnderTest(empty) }
            onNodeWithTag(SearchTags.section("beta")).assert(words("No results"))
        }

    @Test
    fun `a wide window lists the sources beside the results with how far each has got`() =
        runSkikoComposeUiTest(wide) {
            setContent { SearchUnderTest(fixtures.mixed()) }
            onNodeWithTag(SearchTags.RAIL).assertIsDisplayed()
            onNodeWithTag(SearchTags.rail("alpha")).assert(words("6 results"))
            onNodeWithTag(SearchTags.rail("beta")).assert(words("Unavailable"))
            onNodeWithTag(SearchTags.rail("gamma")).assert(words("Searching")).assertIsNotEnabled()
        }

    @Test
    fun `a narrow window has no list of sources`() =
        runSkikoComposeUiTest(phone) {
            setContent { SearchUnderTest(fixtures.mixed()) }
            onNodeWithTag(SearchTags.RAIL).assertDoesNotExist()
        }

    @Test
    fun `a tap on a source in the list scrolls the results to its block`() =
        runSkikoComposeUiTest(wide) {
            setContent { SearchUnderTest(fixtures.long()) }
            onNodeWithTag(SearchTags.section("beta")).assertDoesNotExist()

            onNodeWithTag(SearchTags.rail("beta")).performClick()
            waitForIdle()
            onNodeWithTag(SearchTags.section("beta")).assertIsDisplayed()
        }

    @Test
    fun `a tap on a source that failed opens its page`() =
        runSkikoComposeUiTest(wide) {
            setContent { SearchUnderTest(fixtures.mixed(), { events += it }) }
            onNodeWithTag(SearchTags.rail("beta")).performClick()
            assertEquals(listOf<SearchEvent>(SearchEvent.OpenSource("beta")), events)
        }

    @Test
    fun `the notices above the results say who is still out and who failed and Retry asks everyone again`() =
        runSkikoComposeUiTest(tall) {
            setContent { SearchUnderTest(fixtures.mixed(), { events += it }) }
            onNodeWithTag(SearchTags.NOTICE_PENDING).assert(words("Searching 2 of 3 sources"))
            val failed = "Beta Reader is unavailable right now, showing what\u2019s available from the rest."
            onNodeWithTag(SearchTags.NOTICE_FAILED).assert(hasText(failed))

            onNodeWithTag(SearchTags.NOTICE_RETRY).performClick()
            assertEquals(listOf<SearchEvent>(SearchEvent.Refresh), events)
        }

    @Test
    fun `saved titles that match are the first block of the results and a tap opens one`() =
        runSkikoComposeUiTest(tall) {
            setContent { SearchUnderTest(fixtures.results().copy(librarySuggestions = listOf(fixtures.suggestion())), { events += it }) }
            onNodeWithTag(SearchTags.SUGGESTIONS).assertIsDisplayed()
            onNodeWithTag(SearchTags.suggestion("alpha", "a0")).performClick()
            assertEquals(listOf<SearchEvent>(SearchEvent.OpenSuggestion(SeriesRef("alpha", "a0"))), events)
        }

    @Test
    fun `saved titles also show above a state that has no results`() =
        runSkikoComposeUiTest(phone) {
            setContent { SearchUnderTest(fixtures.noResults().copy(librarySuggestions = listOf(fixtures.suggestion()))) }
            onNodeWithTag(SearchTags.SUGGESTIONS).assertIsDisplayed()
            onNodeWithTag(SearchTags.STATE).assertIsDisplayed()
        }

    // The states

    @Test
    fun `with no source installed the tab says so and leads to Sources`() =
        runSkikoComposeUiTest(phone) {
            setContent { SearchUnderTest(fixtures.noSources(), { events += it }) }
            onNodeWithText("No sources installed", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag(SearchTags.STATE_ACTION).assert(words("Go to Sources")).performClick()
            assertEquals(listOf<SearchEvent>(SearchEvent.OpenSources), events)
        }

    @Test
    fun `with every source switched off the tab says so and the button opens the options`() =
        runSkikoComposeUiTest(phone) {
            setContent { SearchUnderTest(fixtures.nothingToSearch(), { events += it }) }
            onNodeWithText("No sources to search", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag(SearchTags.STATE_ACTION).assert(words("Search Options")).performClick()
            onNodeWithTag(SearchTags.SHEET).assertIsDisplayed()
            assertTrue(events.isEmpty(), "the sheet is the view's")
        }

    @Test
    fun `a search nobody could answer says nothing matches`() =
        runSkikoComposeUiTest(phone) {
            setContent { SearchUnderTest(fixtures.noResults()) }
            onNodeWithText("Nothing in Alpha Scans and Beta Reader matches that search.").assertIsDisplayed()
            onNodeWithTag(SearchTags.STATE_ACTION).assertDoesNotExist()
        }

    @Test
    fun `a search that failed everywhere shows the message of the source and Retry searches the same words again`() =
        runSkikoComposeUiTest(phone) {
            setContent { SearchUnderTest(fixtures.allFailed(), { events += it }) }
            onNodeWithText("Could not reach any source.", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Alpha is offline.").assertIsDisplayed()
            onNodeWithTag(SearchTags.STATE_ACTION).performClick()
            assertEquals(listOf<SearchEvent>(SearchEvent.Submit("tower")), events)
        }

    // The options

    @Test
    fun `the options sheet shows what is set and sends each choice at once`() =
        runSkikoComposeUiTest(tall) {
            setContent { SearchUnderTest(fixtures.results(), { events += it }) }
            onNodeWithTag(SearchTags.OPTIONS).performClick()
            onNodeWithTag(SearchTags.SHEET).assertIsDisplayed()
            onNodeWithTag(SearchTags.scope(SearchMatchScope.All)).assertIsSelected()
            onNodeWithTag(SearchTags.SHEET_SAVE_HISTORY).assertIsOn()
            onNodeWithTag(SearchTags.SHEET_HIDE_EMPTY).assertIsOn()
            onNodeWithTag(SearchTags.source("beta")).assertIsOn()

            onNodeWithTag(SearchTags.scope(SearchMatchScope.Author)).performClick()
            onNodeWithTag(SearchTags.SHEET_SAVE_HISTORY).performClick()
            onNodeWithTag(SearchTags.SHEET_HIDE_EMPTY).performClick()
            onNodeWithTag(SearchTags.source("beta")).performClick()
            onNodeWithTag(SearchTags.SHEET_CLEAR_HISTORY).performClick()
            assertEquals(
                listOf<SearchEvent>(
                    SearchEvent.SetMatchScope(SearchMatchScope.Author),
                    SearchEvent.SetSaveHistory(false),
                    SearchEvent.SetHideEmptySources(false),
                    SearchEvent.SetSourceExcluded("beta", excluded = true),
                    SearchEvent.ClearRecent,
                ),
                events,
            )
        }

    @Test
    fun `Done closes the options`() =
        runSkikoComposeUiTest(phone) {
            setContent { SearchUnderTest(fixtures.idle(), { events += it }) }
            onNodeWithTag(SearchTags.OPTIONS).performClick()
            onNodeWithTag(SearchTags.SHEET_DONE).performClick()
            onNodeWithTag(SearchTags.SHEET).assertDoesNotExist()
            assertTrue(events.isEmpty())
        }

    @Test
    fun `the Type choice is left out while a comic and a novel have the same word`() =
        runSkikoComposeUiTest(phone) {
            setContent { SearchUnderTest(fixtures.idle()) }
            onNodeWithTag(SearchTags.OPTIONS).performClick()
            onNodeWithTag(SearchTags.kind(SearchContentKind.All)).assertDoesNotExist()
        }

    @Test
    fun `with nothing saved Clear Search History does nothing`() =
        runSkikoComposeUiTest(phone) {
            setContent { SearchUnderTest(fixtures.idle().copy(options = fixtures.options.copy(savedSearchCount = 0)), { events += it }) }
            onNodeWithTag(SearchTags.OPTIONS).performClick()
            onNodeWithTag(SearchTags.SHEET_CLEAR_HISTORY).assertIsNotEnabled().assert(words("Nothing saved"))
            assertTrue(events.isEmpty())
        }

    @Test
    fun `a source the Type leaves out says so whatever its switch says`() =
        runSkikoComposeUiTest(tall) {
            val sources = listOf(fixtures.alpha, fixtures.beta.copy(skippedByType = true))
            val skipped = fixtures.idle().copy(options = fixtures.options.copy(sources = sources))
            setContent { SearchUnderTest(skipped) }
            onNodeWithTag(SearchTags.OPTIONS).performClick()
            onNodeWithTag(SearchTags.source("beta")).assert(words("Skipped by Type"))
            onNodeWithTag(SearchTags.source("alpha")).assert(!words("Skipped by Type"))
        }

    // The menu of a cover

    private fun offered(
        state: moe.boundless.feature.search.SearchUiState,
        library: Boolean = true,
        copy: Boolean = true,
        size: Size = phone,
    ): List<CardMenuEntry> {
        var entries = emptyList<CardMenuEntry>()
        runSkikoComposeUiTest(size) {
            setContent {
                val fake = if (library) FakeLibrary() else null
                SearchUnderTest(state, { events += it }, library = fake, copy = if (copy) ({ }) else null, menu = { entries = it })
            }
        }
        return entries
    }

    @Test
    fun `the menu of a shown cover opens it and adds it and copies it`() {
        assertEquals(listOf("Open title", "Add to library", "Copy title"), offered(fixtures.oneCard()).map { it.label })
    }

    @Test
    fun `the menu of a saved cover offers to remove it`() {
        assertEquals(listOf("Open title", "Remove from library", "Copy title"), offered(fixtures.oneCard(saved = true)).map { it.label })
    }

    @Test
    fun `the menu of a hidden cover offers only to show it and to copy it`() {
        assertEquals(listOf("Show cover", "Copy title"), offered(fixtures.oneCard(blurred = true)).map { it.label })
    }

    @Test
    fun `where the host has no library or no clipboard the menu leaves those lines out`() {
        assertEquals(listOf("Open title", "Copy title"), offered(fixtures.oneCard(), library = false).map { it.label })
        assertEquals(listOf("Open title", "Add to library"), offered(fixtures.oneCard(), copy = false).map { it.label })
    }

    @Test
    fun `each line of the menu does what it says`() =
        runSkikoComposeUiTest(phone) {
            val library = FakeLibrary()
            val copied = mutableListOf<String>()
            var entries = emptyList<CardMenuEntry>()
            setContent { SearchUnderTest(fixtures.oneCard(), { events += it }, library, { copied += it }, { entries = it }) }
            val card =
                fixtures
                    .oneCard()
                    .sections
                    .single()
                    .results
                    .single()

            entries[0].onClick()
            entries[1].onClick()
            entries[2].onClick()
            assertEquals(listOf<SearchEvent>(SearchEvent.OpenTitle("alpha", "a0")), events)
            assertEquals(listOf(Triple("alpha", card, SearchContentKind.All)), library.added)
            assertEquals(listOf("The Tower Beyond"), copied)
        }

    @Test
    fun `the menu of a saved cover takes it out of the library`() =
        runSkikoComposeUiTest(phone) {
            val library = FakeLibrary()
            var entries = emptyList<CardMenuEntry>()
            setContent { SearchUnderTest(fixtures.oneCard(saved = true), library = library, menu = { entries = it }) }
            entries[1].onClick()
            assertEquals(listOf("alpha"), library.removed.map { it.first })
            assertTrue(library.added.isEmpty())
        }

    @Test
    fun `Show cover on a hidden cover reveals it`() =
        runSkikoComposeUiTest(phone) {
            var entries = emptyList<CardMenuEntry>()
            setContent { SearchUnderTest(fixtures.oneCard(blurred = true), { events += it }, menu = { entries = it }) }
            entries[0].onClick()
            assertEquals(listOf<SearchEvent>(SearchEvent.RevealCover("alpha", "a0")), events)
        }

    // The notice

    @Test
    fun `a notice is acknowledged once it has been shown`() =
        runSkikoComposeUiTest(phone) {
            setContent { SearchUnderTest(fixtures.results().copy(message = UserMessage(7, "Search options saved.")), { events += it }) }
            onNodeWithTag(LibraryTags.MESSAGE).assertIsDisplayed()
            mainClock.advanceTimeBy(8_000)
            assertEquals(SearchEvent.MessageShown(7), events.last())
        }
}
