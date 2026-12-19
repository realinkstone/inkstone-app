package moe.boundless.feature.settings.leaderboard

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.leaderboard.LeaderboardCategory
import moe.boundless.core.model.leaderboard.LeaderboardEntry
import moe.boundless.core.model.leaderboard.LeaderboardPage
import moe.boundless.core.model.leaderboard.LeaderboardPeriod
import moe.boundless.data.account.leaderboard.LeaderboardRepository
import moe.boundless.feature.settings.runSettingsScreenTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LeaderboardViewModelTest {
    private class Fake(
        var total: Int = 30,
        var fail: AppError? = null,
    ) : LeaderboardRepository {
        val asked = mutableListOf<Triple<LeaderboardCategory, String?, Int>>()

        override suspend fun page(
            category: LeaderboardCategory,
            periodKey: String?,
            offset: Int,
            limit: Int,
        ): Outcome<LeaderboardPage> {
            asked += Triple(category, periodKey, offset)
            fail?.let { return Outcome.Failure(it) }
            val rows =
                (offset + 1..minOf(total, offset + limit)).map { p ->
                    LeaderboardEntry(p, "R$p", null, null, null, 100L - p, "${100 - p}", null, null, null)
                }
            return Outcome.Success(
                LeaderboardPage(
                    category,
                    periodKey ?: "all",
                    if (category.hasPeriods) {
                        listOf(
                            LeaderboardPeriod("all", "All time"),
                            LeaderboardPeriod("week", "Last 7 days"),
                        )
                    } else {
                        emptyList()
                    },
                    total,
                    rows,
                    null,
                ),
            )
        }
    }

    private fun make(
        repo: LeaderboardRepository,
        store: ViewModelStore,
    ): LeaderboardViewModel {
        val factory = viewModelFactory { addInitializer(LeaderboardViewModel::class) { LeaderboardViewModel(repo) } }
        return ViewModelProvider.create(store, factory)[LeaderboardViewModel::class]
    }

    @Test
    fun `the first page loads and more rows join it`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(Fake(), store)
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(LeaderboardPhase.Ready, vm.state.value.phase)
            assertEquals(25, vm.state.value.entries.size)
            assertTrue(vm.state.value.canLoadMore)

            vm.onEvent(LeaderboardEvent.LoadMore)
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(30, vm.state.value.entries.size)
            assertEquals(
                (1..30).toList(),
                vm.state.value.entries
                    .map { it.position },
            )
            assertFalse(vm.state.value.canLoadMore)
            store.clear()
        }

    @Test
    fun `another board or window starts again from page one`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val repo = Fake()
            val vm = make(repo, store)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(LeaderboardEvent.SelectPeriod("week"))
            dispatcher.scheduler.advanceUntilIdle()
            vm.onEvent(LeaderboardEvent.SelectCategory(LeaderboardCategory.Streak))
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(LeaderboardCategory.Streak, vm.state.value.category)
            assertEquals(emptyList(), vm.state.value.periods)
            assertEquals(0, repo.asked.last().third)
            assertEquals("week", repo.asked[1].second)
            store.clear()
        }

    @Test
    fun `a refusal is shown in the server's words and a retry can recover`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val repo = Fake(fail = AppError.Http(500, "The board is resting."))
            val vm = make(repo, store)
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(LeaderboardPhase.Failed, vm.state.value.phase)
            assertEquals("The board is resting.", vm.state.value.failure)

            repo.fail = null
            vm.onEvent(LeaderboardEvent.Refresh)
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(LeaderboardPhase.Ready, vm.state.value.phase)
            store.clear()
        }
}
