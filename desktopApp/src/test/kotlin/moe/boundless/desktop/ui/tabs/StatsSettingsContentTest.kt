package moe.boundless.desktop.ui.tabs

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.core.model.library.StatisticsPeriod
import moe.boundless.core.model.library.UpcomingSettings
import moe.boundless.desktop.ui.BackStack
import moe.boundless.desktop.ui.LocalBackStack
import moe.boundless.desktop.ui.Themed
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Navigator
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.library.tabs.HiddenTitleRow
import moe.boundless.feature.library.tabs.StatsEvent
import moe.boundless.feature.library.tabs.StatsUiState
import moe.boundless.feature.library.tabs.TopTitle
import moe.boundless.feature.library.tabs.UpcomingSettingsEvent
import moe.boundless.feature.library.tabs.UpcomingSettingsUiState
import moe.boundless.feature.library.tabs.UpcomingShelfRow
import moe.boundless.feature.library.tabs.UpcomingSourceRow
import moe.boundless.ui.app.stats.StatsTags
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The Stats page and the Upcoming settings page drawn from fixtures, without a state holder. */
@OptIn(ExperimentalTestApi::class)
class StatsSettingsContentTest {
    private val tower = SeriesRef("alpha", "tower")

    private val stats =
        StatsUiState(
            isLoaded = true,
            hasHistory = true,
            timeOfDayMs =
                List(24) {
                    if (it == 21) {
                        4 * 3_600_000L
                    } else if (it == 9) {
                        3_600_000L
                    } else {
                        0L
                    }
                },
            busiestHour = 21,
            totalTimeReadMs = (11 * 60 + 5) * 60_000L,
            titlesInLibrary = 14,
            chaptersRead = 230,
            streakDays = 1,
            longestStreakDays = 9,
            daysRead = 41,
            lastDays = TabsFixtures.days(),
            thisWeekMs = 5 * 3_600_000L,
            lastWeekMs = 90 * 60_000L,
            busiestWeekday = 6,
            averageMsPerReadingDay = 40 * 60_000L,
            topTitles =
                listOf(
                    TopTitle(tower, "The Tower Beyond", null, null, 4 * 3_600_000L),
                    TopTitle(SeriesRef("alpha", "harbor"), "Quiet Harbor", null, null, 75 * 60_000L),
                ),
            comicsMs = 8 * 3_600_000L,
            novelsMs = 3 * 3_600_000L,
        )

    private fun ComposeUiTest.showStats(
        state: StatsUiState,
        copied: (String) -> Unit = {},
        send: (StatsEvent) -> Unit = {},
    ) = setContent {
        Themed {
            Box(Modifier.size(1000.dp, 760.dp)) {
                StatsContent(state, send, copied)
            }
        }
    }

    private fun ComposeUiTest.scrollTo(text: String): SemanticsNodeInteraction {
        onNodeWithTag(StatsTags.LIST).performScrollToNode(hasText(text, ignoreCase = true))
        return onNode(hasText(text, ignoreCase = true))
    }

    @Test
    fun `the stats page shows the time and the counts`() =
        runComposeUiTest {
            showStats(stats)

            onNodeWithTag(StatsTags.HERO).assertIsDisplayed()
            onNodeWithTag(StatsTags.STRIP).assertIsDisplayed()
            onNode(hasText("230")).assertIsDisplayed()
            shot("tabs-stats-wide")
        }

    @Test
    fun `the most read titles open on a click and the menu copies them`() =
        runComposeUiTest {
            val events = mutableListOf<StatsEvent>()
            val copied = mutableListOf<String>()
            showStats(stats, copied = { copied += it }, send = { events += it })

            scrollTo("The Tower Beyond").performClick()
            assertEquals(listOf<StatsEvent>(StatsEvent.OpenTitle(tower)), events)

            scrollTo("Quiet Harbor").performMouseInput { rightClick() }
            onNodeWithText("Copy title").performClick()
            assertEquals(listOf("Quiet Harbor"), copied)
        }

    @Test
    fun `the period and type pickers send the one chosen`() =
        runComposeUiTest {
            val events = mutableListOf<StatsEvent>()
            showStats(stats.copy(period = StatisticsPeriod.Month), send = { events += it })

            onAllNodes(hasText("3 Months", ignoreCase = true) and hasClickAction())[0].performClick()
            onAllNodes(hasText("Novels", ignoreCase = true) and hasClickAction())[0].performClick()

            assertEquals(
                listOf<StatsEvent>(
                    StatsEvent.SetPeriod(StatisticsPeriod.ThreeMonths),
                    StatsEvent.SetContentKind(LibraryContentType.Novels),
                ),
                events,
            )
        }

    @Test
    fun `the page says when collecting is off`() =
        runComposeUiTest {
            showStats(stats.copy(collectEnabled = false))
            onNode(hasText("Statistics are off.", ignoreCase = true)).assertIsDisplayed()
        }

    @Test
    fun `the two switches send the flip`() =
        runComposeUiTest {
            val events = mutableListOf<StatsEvent>()
            showStats(stats.copy(showReadingTimeEstimate = false), send = { events += it })

            scrollTo("Reading statistics").performClick()
            scrollTo("Time left estimate").performClick()

            assertEquals(listOf<StatsEvent>(StatsEvent.SetCollectEnabled(false), StatsEvent.SetShowReadingTimeEstimate(true)), events)
        }

    @Test
    fun `nothing read yet says so`() =
        runComposeUiTest {
            showStats(StatsUiState(isLoaded = true))

            onNodeWithContentDescription("Nothing read yet").assertIsDisplayed()
            shot("tabs-stats-empty")
        }
}
