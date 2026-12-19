package moe.boundless.feature.social

import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.community.BoardScope
import moe.boundless.core.model.leaderboard.LeaderboardCategory
import moe.boundless.data.social.CommunityError
import moe.boundless.feature.social.home.BoardPhase
import moe.boundless.feature.social.home.CommunityHomeEvent
import moe.boundless.feature.social.home.CommunityHomeViewModel
import moe.boundless.feature.social.home.CommunitySegment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeTest {
    @Test
    fun `the first page loads and more rows join it`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val vm = make(store) { CommunityHomeViewModel(FakeBoards()) }
            d.scheduler.advanceUntilIdle()
            assertEquals(BoardPhase.Ready, vm.state.value.phase)
            assertEquals(25, vm.state.value.entries.size)
            vm.onEvent(CommunityHomeEvent.LoadMore)
            d.scheduler.advanceUntilIdle()
            assertEquals(
                (1..30).toList(),
                vm.state.value.entries
                    .map { it.position },
            )
            assertFalse(vm.state.value.canLoadMore)
            store.clear()
        }

    @Test
    fun `the friends scope drops the discord board and starts clean`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val boards = FakeBoards()
            val vm = make(store) { CommunityHomeViewModel(boards) }
            d.scheduler.advanceUntilIdle()
            vm.onEvent(CommunityHomeEvent.SelectScope(BoardScope.Friends))
            d.scheduler.advanceUntilIdle()
            assertEquals(LeaderboardCategory.Chapters, vm.state.value.category)
            assertEquals(3, vm.state.value.categories.size)
            vm.onEvent(CommunityHomeEvent.SelectCategory(LeaderboardCategory.Discord))
            assertEquals(LeaderboardCategory.Chapters, vm.state.value.category)
            assertEquals(BoardScope.Friends, boards.asked.last()[0])
            vm.onEvent(CommunityHomeEvent.SelectScope(BoardScope.Guilds))
            d.scheduler.advanceUntilIdle()
            assertEquals(emptyList(), vm.state.value.categories)
            assertEquals("2026-11", vm.state.value.season)
            store.clear()
        }

    @Test
    fun `a late answer for a board the reader left is dropped`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val boards = FakeBoards()
            val vm = make(store) { CommunityHomeViewModel(boards) }
            d.scheduler.advanceUntilIdle()
            boards.gate = CompletableDeferred()
            vm.onEvent(CommunityHomeEvent.SelectCategory(LeaderboardCategory.Time))
            d.scheduler.advanceUntilIdle()
            boards.total = 3
            vm.onEvent(CommunityHomeEvent.SelectCategory(LeaderboardCategory.Streak))
            boards.gate?.complete(Unit)
            d.scheduler.advanceUntilIdle()
            assertEquals(LeaderboardCategory.Streak, vm.state.value.category)
            assertEquals(3, vm.state.value.total)
            store.clear()
        }

    @Test
    fun `a signed out friends board asks for a sign in and a retry recovers`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val boards = FakeBoards().apply { fail = CommunityError.Unauthorized() }
            val vm = make(store) { CommunityHomeViewModel(boards) }
            vm.onEvent(CommunityHomeEvent.SelectScope(BoardScope.Friends))
            d.scheduler.advanceUntilIdle()
            assertEquals(BoardPhase.Failed, vm.state.value.phase)
            assertTrue(vm.state.value.needsSignIn)
            boards.fail = null
            vm.onEvent(CommunityHomeEvent.Refresh)
            d.scheduler.advanceUntilIdle()
            assertEquals(BoardPhase.Ready, vm.state.value.phase)
            assertNull(vm.state.value.error)
            store.clear()
        }

    @Test
    fun `choosing a segment keeps the board and a season window reloads it`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val boards = FakeBoards()
            val vm = make(store) { CommunityHomeViewModel(boards) }
            d.scheduler.advanceUntilIdle()
            vm.onEvent(CommunityHomeEvent.SelectSegment(CommunitySegment.Guilds))
            assertEquals(CommunitySegment.Guilds, vm.state.value.segment)
            vm.onEvent(CommunityHomeEvent.SelectScope(BoardScope.Guilds))
            d.scheduler.advanceUntilIdle()
            vm.onEvent(CommunityHomeEvent.SelectWindow("2026-10"))
            d.scheduler.advanceUntilIdle()
            assertEquals("2026-10", boards.asked.last()[2])
            assertEquals(CommunitySegment.Guilds, vm.state.value.segment)
            store.clear()
        }

    @Test
    fun `unranked guilds follow every loaded row and survive a refresh`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val boards = FakeBoards().apply { guildSlugs = true }
            val guilds = FakeGuilds()
            val vm = make(store) { CommunityHomeViewModel(boards, guilds) }
            d.scheduler.advanceUntilIdle()
            vm.onEvent(CommunityHomeEvent.SelectScope(BoardScope.Guilds))
            d.scheduler.advanceUntilIdle()
            assertEquals(
                listOf("g1", "g2", "g3", "g4", "g5"),
                vm.state.value.unranked
                    .map { it.slug },
            )
            vm.onEvent(CommunityHomeEvent.Refresh)
            d.scheduler.advanceUntilIdle()
            assertEquals(5, vm.state.value.unranked.size)
            assertEquals(2, guilds.calls.count { it.startsWith("discover") })
            vm.onEvent(CommunityHomeEvent.LoadMore)
            d.scheduler.advanceUntilIdle()
            assertTrue(
                vm.state.value.unranked
                    .isEmpty(),
            )
            store.clear()
        }

    @Test
    fun `a past season shows no unranked guilds`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val boards = FakeBoards().apply { guildSlugs = true }
            val guilds = FakeGuilds()
            val vm = make(store) { CommunityHomeViewModel(boards, guilds) }
            d.scheduler.advanceUntilIdle()
            vm.onEvent(CommunityHomeEvent.SelectScope(BoardScope.Guilds))
            d.scheduler.advanceUntilIdle()
            vm.onEvent(CommunityHomeEvent.SelectWindow("2026-10"))
            d.scheduler.advanceUntilIdle()
            assertTrue(
                vm.state.value.unranked
                    .isEmpty(),
            )
            assertEquals(1, guilds.calls.count { it.startsWith("discover") })
            store.clear()
        }

    @Test
    fun `a waiting handoff opens its segment now or when it arrives`() =
        runSocialTest { d ->
            val store = ViewModelStore()
            val handoff =
                moe.boundless.core.common
                    .CommunityHandoff()
            handoff.request(moe.boundless.core.common.CommunityHandoffSegment.Friends)
            val vm = make(store) { CommunityHomeViewModel(FakeBoards(), null, handoff) }
            d.scheduler.advanceUntilIdle()
            assertEquals(CommunitySegment.Friends, vm.state.value.segment)
            assertNull(handoff.pending.value)
            vm.onEvent(CommunityHomeEvent.SelectSegment(CommunitySegment.Boards))
            handoff.request(moe.boundless.core.common.CommunityHandoffSegment.Guilds)
            d.scheduler.advanceUntilIdle()
            assertEquals(CommunitySegment.Guilds, vm.state.value.segment)
            store.clear()
        }
}
