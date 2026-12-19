package moe.boundless.ui.app.settings.upcoming

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.core.model.library.UpcomingSettings
import moe.boundless.feature.library.tabs.HiddenTitleRow
import moe.boundless.feature.library.tabs.UpcomingSettingsEvent
import moe.boundless.feature.library.tabs.UpcomingSettingsUiState
import moe.boundless.feature.library.tabs.UpcomingShelfRow
import moe.boundless.feature.library.tabs.UpcomingSourceRow
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.assertSent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tap
import moe.boundless.ui.app.settings.tapBack
import moe.boundless.ui.app.settings.word
import moe.boundless.ui.app.settings.wordAt
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class UpcomingSettingsScreenTest {
    private val loaded =
        UpcomingSettingsUiState(
            isLoaded = true,
            settings = UpcomingSettings(horizonDays = 14, maxBacklog = 5),
            horizonChoices = listOf(7, 14, 30),
            backlogChoices = listOf(0, 5, 10),
            shelves = listOf(UpcomingShelfRow("s1", "Favourites", 4, false), UpcomingShelfRow("s2", "Later", 2, true)),
            sources = listOf(UpcomingSourceRow("src1", "MangaDex", 9, false)),
            hiddenTitles = listOf(HiddenTitleRow("k1", "Hidden One"), HiddenTitleRow("k2", "Hidden Two")),
        )

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            mint { UpcomingSettingsScreen(UpcomingSettingsUiState(), {}, {}, animate = false) }
            onNodeWithTag(UpcomingSettingsTags.SCREEN).assertIsDisplayed()
            word("What to predict").assertDoesNotExist()
            onNodeWithTag(UpcomingSettingsTags.SHELVES).assertDoesNotExist()
        }

    @Test
    fun `the horizon choices send their days and the one in force is marked`() =
        runComposeUiTest {
            val sent = Sent<UpcomingSettingsEvent>()
            mint { UpcomingSettingsScreen(loaded, sent.send, {}, animate = false) }
            word("14d").assertIsSelected()
            word("Titles expected within 14 days").assertExists()
            tap("7d")
            tap("30d")
            assertSent(listOf(UpcomingSettingsEvent.SetHorizon(7), UpcomingSettingsEvent.SetHorizon(30)), sent.all)
        }

    @Test
    fun `each quality sends its confidence`() =
        runComposeUiTest {
            val sent = Sent<UpcomingSettingsEvent>()
            mint { UpcomingSettingsScreen(loaded, sent.send, {}, animate = false) }
            word("Titles with a regular rhythm").assertExists()
            tap("Any")
            tap("Steady")
            tap("Clockwork")
            assertSent(
                listOf(
                    ReleaseConfidence.Low,
                    ReleaseConfidence.Medium,
                    ReleaseConfidence.High,
                ).map { UpcomingSettingsEvent.SetMinimumConfidence(it) },
                sent.all,
            )
        }

    @Test
    fun `the section switches send their flips and their notes follow`() =
        runComposeUiTest {
            val sent = Sent<UpcomingSettingsEvent>()
            mint { UpcomingSettingsScreen(loaded, sent.send, {}, animate = false) }
            word("Titles past their day are listed as Late").performScrollTo().assertExists()
            onNodeWithTag("upcoming_late").performScrollTo().performClick()
            onNodeWithTag("upcoming_stalled").performScrollTo().performClick()
            onNodeWithTag("upcoming_started").performScrollTo().performClick()
            onNodeWithTag("upcoming_pinned").performScrollTo().performClick()
            assertSent(
                listOf(
                    UpcomingSettingsEvent.SetShowOverdue(false),
                    UpcomingSettingsEvent.SetShowStalled(true),
                    UpcomingSettingsEvent.SetOnlyStarted(false),
                    UpcomingSettingsEvent.SetPinnedOnly(true),
                ),
                sent.all,
            )
        }

    @Test
    fun `the backlog choices send their count with zero as off`() =
        runComposeUiTest {
            val sent = Sent<UpcomingSettingsEvent>()
            mint { UpcomingSettingsScreen(loaded, sent.send, {}, animate = false) }
            word("Titles with more than 5 unread chapters are left out").performScrollTo().assertExists()
            tap("Off")
            tap("10")
            assertSent(listOf(UpcomingSettingsEvent.SetMaxBacklog(0), UpcomingSettingsEvent.SetMaxBacklog(10)), sent.all)
        }

    @Test
    fun `the leave out rows sum up what is listed`() =
        runComposeUiTest {
            mint { UpcomingSettingsScreen(loaded, {}, {}, animate = false) }
            onNodeWithTag(UpcomingSettingsTags.SHELVES).performScrollTo()
            word("2 of 3 listed").assertExists()
            word("All listed").assertExists()
            word("2 titles").assertExists()
        }

    @Test
    fun `the shelves sheet sends its switches`() =
        runComposeUiTest {
            val sent = Sent<UpcomingSettingsEvent>()
            mint { UpcomingSettingsScreen(loaded, sent.send, {}, animate = false) }
            onNodeWithTag(UpcomingSettingsTags.SHELVES).performScrollTo().performClick()
            tap("Titles on no shelf")
            tap("Favourites")
            tap("Later")
            assertSent(
                listOf(
                    UpcomingSettingsEvent.SetIncludeUncategorized(false),
                    UpcomingSettingsEvent.SetShelfSkipped("s1", true),
                    UpcomingSettingsEvent.SetShelfSkipped("s2", false),
                ),
                sent.all,
            )
        }

    @Test
    fun `the sources sheet sends its switch`() =
        runComposeUiTest {
            val sent = Sent<UpcomingSettingsEvent>()
            mint { UpcomingSettingsScreen(loaded, sent.send, {}, animate = false) }
            onNodeWithTag(UpcomingSettingsTags.SOURCES).performScrollTo().performClick()
            tap("MangaDex")
            assertSent(listOf<UpcomingSettingsEvent>(UpcomingSettingsEvent.SetSourceSkipped("src1", true)), sent.all)
        }

    @Test
    fun `the hidden sheet shows each title again or all of them`() =
        runComposeUiTest {
            val sent = Sent<UpcomingSettingsEvent>()
            mint { UpcomingSettingsScreen(loaded, sent.send, {}, animate = false) }
            onNodeWithTag(UpcomingSettingsTags.HIDDEN).performScrollTo().performClick()
            word("Hidden One").assertExists()
            wordAt("Show again", 1).performClick()
            word("Show all again").performClick()
            assertSent(listOf(UpcomingSettingsEvent.ShowTitleAgain("k2"), UpcomingSettingsEvent.ShowAllTitlesAgain), sent.all)
        }

    @Test
    fun `no hidden titles says none and offers no show all`() =
        runComposeUiTest {
            mint { UpcomingSettingsScreen(loaded.copy(hiddenTitles = emptyList()), {}, {}, animate = false) }
            onNodeWithTag(UpcomingSettingsTags.HIDDEN).performScrollTo().performClick()
            word("Show all again").assertDoesNotExist()
        }

    @Test
    fun `reset shows only for custom settings and sends its event`() =
        runComposeUiTest {
            mint { UpcomingSettingsScreen(loaded, {}, {}, animate = false) }
            onNodeWithTag(UpcomingSettingsTags.RESET).assertDoesNotExist()
        }

    @Test
    fun `custom settings offer reset`() =
        runComposeUiTest {
            val sent = Sent<UpcomingSettingsEvent>()
            mint { UpcomingSettingsScreen(loaded.copy(isCustom = true), sent.send, {}, animate = false) }
            onNodeWithTag(UpcomingSettingsTags.RESET).performScrollTo().performClick()
            assertSent(listOf<UpcomingSettingsEvent>(UpcomingSettingsEvent.Reset), sent.all)
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { UpcomingSettingsScreen(loaded, {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
