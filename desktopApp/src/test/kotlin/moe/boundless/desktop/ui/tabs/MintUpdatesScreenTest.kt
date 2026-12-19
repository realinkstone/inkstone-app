package moe.boundless.desktop.ui.tabs

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.library.tabs.UpdatesDay
import moe.boundless.feature.library.tabs.UpdatesEvent
import moe.boundless.feature.library.tabs.UpdatesUiState
import moe.boundless.ui.app.CardMenuEntry
import moe.boundless.ui.app.library.LibraryTags
import moe.boundless.ui.app.updates.UpdatesTags
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the shared Mint Updates screen does when it is touched: each gesture sends the one event its state asks for. */
@OptIn(ExperimentalTestApi::class)
class MintUpdatesScreenTest {
    private val events = mutableListOf<UpdatesEvent>()
    private val feed = MintUpdatesFixtures.feed()
    private val tall = Size(420f, 2800f)

    @Test
    fun `the feed lists its days and titles with how many chapters are new`() =
        runSkikoComposeUiTest(tall) {
            setContent { UpdatesUnderTest(feed) }
            onNodeWithTag(UpdatesTags.SUBTITLE).assert(hasText("10 titles with new chapters", ignoreCase = true))
            for (day in UpdatesDay.entries) onNodeWithTag(UpdatesTags.day(day)).assertIsDisplayed()
            onNodeWithTag(UpdatesTags.row("alpha", "a")).assertIsDisplayed()
            onNodeWithText("The Tower Beyond").assertIsDisplayed()
            onAllNodesWithText("+2").assertCountEquals(2)
            onAllNodesWithContentDescription("2 new chapters").assertCountEquals(2)
            onAllNodesWithContentDescription("1 new chapter").assertCountEquals(3)
            onNodeWithContentDescription("7 new chapters").assertIsDisplayed()
            onNodeWithContentDescription("Pinned").assertIsDisplayed()
        }

    @Test
    fun `one title reads as one title`() =
        runComposeUiTest {
            val one = feed.copy(groups = feed.groups.take(1).map { it.copy(rows = it.rows.take(1)) }, total = 1)
            setContent { UpdatesUnderTest(one) }
            onNodeWithTag(UpdatesTags.SUBTITLE).assert(hasText("1 title with new chapters", ignoreCase = true))
        }

    @Test
    fun `the page says it is loading until the state is read`() =
        runComposeUiTest {
            setContent { UpdatesUnderTest(UpdatesUiState()) }
            onNodeWithTag(UpdatesTags.LOADING).assertIsDisplayed()
            onNodeWithTag(UpdatesTags.SUBTITLE).assertDoesNotExist()
        }

    @Test
    fun `nothing new says all caught up and offers a check`() =
        runComposeUiTest {
            setContent { UpdatesUnderTest(UpdatesUiState(isLoaded = true), { events += it }) }
            onNodeWithTag(UpdatesTags.EMPTY).assertIsDisplayed()
            onNodeWithTag(UpdatesTags.SUBTITLE).assert(hasText("All caught up", ignoreCase = true))
            onNodeWithTag(UpdatesTags.EMPTY_ACTION).performClick()
            assertEquals(listOf<UpdatesEvent>(UpdatesEvent.CheckNow), events)
        }

    @Test
    fun `the check button asks for a check`() =
        runComposeUiTest {
            setContent { UpdatesUnderTest(feed, { events += it }) }
            onNodeWithTag(UpdatesTags.CHECK_BUTTON).performClick()
            assertEquals(listOf<UpdatesEvent>(UpdatesEvent.CheckNow), events)
        }

    @Test
    fun `a check that runs says so and cannot be asked again`() =
        runComposeUiTest {
            setContent { UpdatesUnderTest(feed.copy(isChecking = true), { events += it }) }
            onNodeWithTag(UpdatesTags.CHECK_BUTTON).assertIsNotEnabled()
            onNodeWithContentDescription("Checking your library").assertIsDisplayed()
            onNodeWithContentDescription("Check for updates").assertDoesNotExist()
            assertTrue(events.isEmpty())
        }

    @Test
    fun `a tap on a title opens it`() =
        runComposeUiTest {
            setContent { UpdatesUnderTest(feed, { events += it }) }
            onNodeWithText("Quiet Harbor").performClick()
            assertEquals(listOf<UpdatesEvent>(UpdatesEvent.OpenTitle(SeriesRef("alpha", "b"))), events)
        }

    @Test
    fun `a title offers to open it, and nothing more where the host cannot copy`() =
        runComposeUiTest {
            var offered = emptyList<CardMenuEntry>()
            setContent { UpdatesUnderTest(feed, menu = { offered = it }) }
            assertEquals(listOf("Open title"), offered.map { it.label })
        }

    @Test
    fun `a title offers to copy itself where the host can copy`() =
        runComposeUiTest {
            var offered = emptyList<CardMenuEntry>()
            setContent { UpdatesUnderTest(feed, copy = {}, menu = { offered = it }) }
            assertEquals(listOf("Open title", "Copy title"), offered.map { it.label })
        }

    @Test
    fun `the options button opens the feed options with the limit and the grouping in force`() =
        runComposeUiTest {
            setContent { UpdatesUnderTest(feed.copy(limit = 100), { events += it }) }
            onNodeWithTag(UpdatesTags.OPTIONS_BUTTON).performClick()
            onNodeWithTag(UpdatesTags.OPTIONS).assertIsDisplayed()
            onNodeWithTag(UpdatesTags.limit(100)).assertIsSelected()
            onNodeWithTag(UpdatesTags.GROUP).assertIsOn()

            onNodeWithTag(UpdatesTags.limit(500)).performClick()
            onNodeWithTag(UpdatesTags.GROUP).performClick()
            assertEquals(listOf<UpdatesEvent>(UpdatesEvent.SetLimit(500), UpdatesEvent.SetGroupByDate(false)), events)
        }

    @Test
    fun `Done closes the options`() =
        runComposeUiTest {
            setContent { UpdatesUnderTest(feed, { events += it }) }
            onNodeWithTag(UpdatesTags.OPTIONS_BUTTON).performClick()
            onNodeWithTag(UpdatesTags.OPTIONS_DONE).performClick()
            onNodeWithTag(UpdatesTags.OPTIONS).assertDoesNotExist()
            assertTrue(events.isEmpty())
        }

    @Test
    fun `clearing asks first, and Cancel returns to the options without clearing`() =
        runComposeUiTest {
            setContent { UpdatesUnderTest(feed, { events += it }) }
            onNodeWithTag(UpdatesTags.OPTIONS_BUTTON).performClick()
            onNodeWithTag(UpdatesTags.CLEAR).performClick()
            onNodeWithTag(UpdatesTags.CLEAR_DIALOG).assertIsDisplayed()
            assertTrue(events.isEmpty(), "asking is not clearing")

            onNodeWithTag(UpdatesTags.CLEAR_CANCEL).performClick()
            onNodeWithTag(UpdatesTags.CLEAR_DIALOG).assertDoesNotExist()
            onNodeWithTag(UpdatesTags.OPTIONS).assertIsDisplayed()
            assertTrue(events.isEmpty())
        }

    @Test
    fun `Clear feed keeps the badges, Clear feed and badges clears both, and either closes the options`() =
        runComposeUiTest {
            setContent { UpdatesUnderTest(feed, { events += it }) }
            onNodeWithTag(UpdatesTags.OPTIONS_BUTTON).performClick()
            onNodeWithTag(UpdatesTags.CLEAR).performClick()
            onNodeWithTag(UpdatesTags.CLEAR_FEED).performClick()
            assertEquals(listOf<UpdatesEvent>(UpdatesEvent.ClearFeed(alsoBadges = false)), events)
            onNodeWithTag(UpdatesTags.CLEAR_DIALOG).assertDoesNotExist()
            onNodeWithTag(UpdatesTags.OPTIONS).assertDoesNotExist()

            onNodeWithTag(UpdatesTags.OPTIONS_BUTTON).performClick()
            onNodeWithTag(UpdatesTags.CLEAR).performClick()
            onNodeWithTag(UpdatesTags.CLEAR_BADGES).performClick()
            assertEquals(UpdatesEvent.ClearFeed(alsoBadges = true), events.last())
        }

    @Test
    fun `a feed that is not grouped by date lists the titles under no heading`() =
        runSkikoComposeUiTest(tall) {
            setContent { UpdatesUnderTest(MintUpdatesFixtures.ungrouped()) }
            onNodeWithText("The Tower Beyond").assertIsDisplayed()
            onNodeWithText("Dandadan").assertIsDisplayed()
            for (day in UpdatesDay.entries) onNodeWithTag(UpdatesTags.day(day)).assertDoesNotExist()
        }

    @Test
    fun `the day in view stays pinned at the top while its titles scroll`() =
        runComposeUiTest {
            setContent { UpdatesUnderTest(MintUpdatesFixtures.many(40)) }
            onNodeWithTag(UpdatesTags.LIST).performScrollToIndex(20)
            waitForIdle()
            onNodeWithTag(UpdatesTags.day(UpdatesDay.Today)).assertIsDisplayed()
            onNodeWithText("Many 21").assertIsDisplayed()
        }

    @Test
    fun `as a tab the page has no back button`() =
        runComposeUiTest {
            setContent { UpdatesUnderTest(feed) }
            onNodeWithTag(UpdatesTags.BACK).assertDoesNotExist()
        }

    @Test
    fun `pushed over the shell the page has a back button that goes back`() =
        runComposeUiTest {
            var backs = 0
            setContent { UpdatesUnderTest(feed, onBack = { backs++ }) }
            onNodeWithTag(UpdatesTags.BACK).performClick()
            assertEquals(1, backs)
        }

    @Test
    fun `a notice is acknowledged once it has been shown`() =
        runComposeUiTest {
            val state = feed.copy(message = UserMessage(7, "Updates feed cleared."))
            setContent { UpdatesUnderTest(state, { events += it }) }
            onNodeWithTag(LibraryTags.MESSAGE).assertIsDisplayed()
            mainClock.advanceTimeBy(8_000)
            assertEquals(UpdatesEvent.MessageShown(7), events.last())
        }
}
