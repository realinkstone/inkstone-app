package moe.boundless.ui.app.community

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.leaderboard.LeaderboardEntry
import moe.boundless.feature.downloads.screen.DownloadQueueUiState
import moe.boundless.feature.settings.leaderboard.LeaderboardEvent
import moe.boundless.feature.settings.leaderboard.LeaderboardPhase
import moe.boundless.feature.settings.leaderboard.LeaderboardUiState
import moe.boundless.ui.app.downloads.DownloadQueueScreen
import moe.boundless.ui.app.downloads.DownloadQueueTags
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import kotlin.test.Test
import kotlin.test.assertEquals

/** The leaderboard and the download queue, drawn by the shared Mint screens. */
@OptIn(ExperimentalTestApi::class)
class CommunityPagesTest {
    private fun entry(position: Int) =
        LeaderboardEntry(position, "Reader $position", null, null, null, 100L - position, "${100 - position} pts", null, null, null)

    @Test
    fun `leaderboard shows Show more while rows are not loaded and asks for them`() =
        runComposeUiTest {
            val sent = Sent<LeaderboardEvent>()
            val state = LeaderboardUiState(phase = LeaderboardPhase.Ready, entries = (1..12).map(::entry), total = 40)
            mint { LeaderboardScreen(state, sent.send, {}, animate = false) }
            onNodeWithTag(LeaderboardTags.SCREEN).assertIsDisplayed()
            onNodeWithTag(LeaderboardTags.MORE).performScrollTo().performClick()
            assertEquals(listOf<LeaderboardEvent>(LeaderboardEvent.LoadMore), sent.all)
        }

    @Test
    fun `an empty download queue says so`() =
        runComposeUiTest {
            mint { DownloadQueueScreen(DownloadQueueUiState(isLoaded = true), {}, {}, animate = false) }
            onNodeWithTag(DownloadQueueTags.EMPTY).assertExists()
        }
}
