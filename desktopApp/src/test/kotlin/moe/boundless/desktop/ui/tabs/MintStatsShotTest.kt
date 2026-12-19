package moe.boundless.desktop.ui.tabs

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.SeriesRef
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.library.tabs.StatsUiState
import moe.boundless.feature.library.tabs.TopTitle
import moe.boundless.ui.app.stats.StatsScreen
import moe.boundless.ui.app.stats.StatsTags
import moe.boundless.ui.mint.MintTheme
import kotlin.test.Test

/** The shared Mint Stats screen drawn from a fixture at phone size, for a person to look at. */
@OptIn(ExperimentalTestApi::class)
class MintStatsShotTest {
    private val stats =
        StatsUiState(
            isLoaded = true,
            hasHistory = true,
            timeOfDayMs =
                List(24) {
                    if (it == 21) {
                        4 * 3_600_000L
                    } else if (it in 8..10) {
                        3_600_000L
                    } else {
                        0L
                    }
                },
            busiestHour = 21,
            totalTimeReadMs = ((7 * 24 + 9) * 60 + 42) * 60_000L,
            titlesInLibrary = 20,
            chaptersRead = 523,
            streakDays = 0,
            longestStreakDays = 11,
            daysRead = 41,
            lastDays = TabsFixtures.days(),
            thisWeekMs = 221 * 60_000L,
            lastWeekMs = 558 * 60_000L,
            busiestWeekday = 6,
            averageMsPerReadingDay = 40 * 60_000L,
            topTitles =
                listOf(
                    TopTitle(SeriesRef("a", "1"), "The Tower Beyond", null, null, 4 * 3_600_000L),
                    TopTitle(SeriesRef("a", "2"), "Quiet Harbor", null, null, 75 * 60_000L),
                    TopTitle(SeriesRef("a", "3"), "Re:Zero kara Hajimeru Isekai Seikatsu Ex", null, null, 40 * 60_000L),
                ),
            comicsMs = 8 * 3_600_000L,
            novelsMs = 3 * 3_600_000L,
        )

    @Test
    fun `the mint stats screen at phone size`() =
        runComposeUiTest {
            setContent {
                MintTheme {
                    Box(Modifier.size(402.dp, 760.dp)) {
                        StatsScreen(stats, {}, {}, {}, animate = false)
                    }
                }
            }
            waitForIdle()
            shot("mint-stats-phone")
            onNodeWithTag(StatsTags.LIST).performScrollToIndex(6)
            waitForIdle()
            shot("mint-stats-phone-2")
            onNodeWithTag(StatsTags.LIST).performScrollToIndex(10)
            waitForIdle()
            shot("mint-stats-phone-3")
        }
}
