package moe.boundless.feature.social

import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.community.JoinStatus
import moe.boundless.core.model.community.SeasonMine
import moe.boundless.core.model.community.SeasonResult
import moe.boundless.data.social.CommunityError
import moe.boundless.feature.social.guilds.MemorySeasonSeenStore
import moe.boundless.feature.social.guilds.SeasonEndedEvent
import moe.boundless.feature.social.guilds.SeasonEndedViewModel
import moe.boundless.feature.social.guilds.SeasonPhase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SeasonAndModuleTest {
    private val result = SeasonResult("2026-10", listOf(card()), SeasonMine(2, null, 10, 5, 0.2))

    @Test
    fun `the season ended screen shows once and then stays hidden`() =
        runSocialTest { d ->
            val seen = MemorySeasonSeenStore()
            val boards = FakeBoards().apply { season = result }
            val first = SeasonEndedViewModel(boards, seen)
            d.scheduler.advanceUntilIdle()
            assertEquals(SeasonPhase.Show, first.state.value.phase)
            assertEquals(
                "2026-10",
                first.state.value.result
                    ?.season,
            )
            first.onEvent(SeasonEndedEvent.Dismiss)
            d.scheduler.advanceUntilIdle()
            assertEquals(SeasonPhase.Hidden, first.state.value.phase)
            assertEquals("2026-10", seen.lastSeen())
            val again = SeasonEndedViewModel(boards, seen)
            d.scheduler.advanceUntilIdle()
            assertEquals(SeasonPhase.Hidden, again.state.value.phase)
            boards.season = result.copy(season = "2026-11")
            val next = SeasonEndedViewModel(boards, seen)
            d.scheduler.advanceUntilIdle()
            assertEquals(SeasonPhase.Show, next.state.value.phase)
        }

    @Test
    fun `no finished season or a failed call hides the screen`() =
        runSocialTest { d ->
            val boards = FakeBoards()
            val none = SeasonEndedViewModel(boards, MemorySeasonSeenStore())
            d.scheduler.advanceUntilIdle()
            assertEquals(SeasonPhase.Hidden, none.state.value.phase)
            boards.seasonFail = CommunityError.Unauthorized()
            val failed = SeasonEndedViewModel(boards, MemorySeasonSeenStore())
            d.scheduler.advanceUntilIdle()
            assertEquals(SeasonPhase.Hidden, failed.state.value.phase)
            assertNull(failed.state.value.result)
        }

    @Test
    fun `refusals map to door states and other refusals do not`() {
        assertEquals(JoinStatus.Cooldown(5), CommunityBlocks.statusFor(CommunityError.Cooldown(5)))
        assertNull(CommunityBlocks.statusFor(CommunityError.Cooldown(null)))
        assertEquals(JoinStatus.Banned, CommunityBlocks.statusFor(CommunityError.Banned()))
        assertEquals(JoinStatus.Pending, CommunityBlocks.statusFor(CommunityError.Pending()))
        assertEquals(JoinStatus.Waitlisted, CommunityBlocks.statusFor(CommunityError.Full()))
        assertNull(CommunityBlocks.statusFor(CommunityError.Filtered("answer")))
        assertNull(CommunityBlocks.statusFor(CommunityError.Limit(null)))
    }
}
