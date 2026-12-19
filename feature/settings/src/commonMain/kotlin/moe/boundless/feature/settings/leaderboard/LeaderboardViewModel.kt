package moe.boundless.feature.settings.leaderboard

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.leaderboard.LeaderboardCategory
import moe.boundless.data.account.leaderboard.LeaderboardRepository

private const val PAGE_SIZE = 25

/**
 * State holder of the Leaderboards page. One board is shown at a time; changing the board or its window loads page one again, and
 * a late answer for a board the reader has left is dropped. Every number and label is the server's own.
 */
public class LeaderboardViewModel internal constructor(
    private val boards: LeaderboardRepository,
) : ScreenViewModel<LeaderboardUiState, LeaderboardEvent>() {
    private val mutableState = MutableStateFlow(LeaderboardUiState())
    override val state: StateFlow<LeaderboardUiState> = mutableState.asStateFlow()

    private var job: Job? = null

    init {
        load(reset = true)
    }

    override fun onEvent(event: LeaderboardEvent) {
        when (event) {
            is LeaderboardEvent.SelectCategory -> {
                if (event.category == mutableState.value.category) return
                mutableState.update { LeaderboardUiState(category = event.category) }
                load(reset = true)
            }

            is LeaderboardEvent.SelectPeriod -> {
                if (event.key == mutableState.value.periodKey) return
                mutableState.update {
                    it.copy(
                        periodKey = event.key,
                        phase = LeaderboardPhase.Loading,
                        entries = emptyList(),
                        total = 0,
                        me = null,
                        failure = null,
                    )
                }
                load(reset = true)
            }

            LeaderboardEvent.Refresh -> {
                mutableState.update { it.copy(phase = LeaderboardPhase.Loading, failure = null) }
                load(reset = true)
            }

            LeaderboardEvent.LoadMore -> {
                val now = mutableState.value
                if (now.phase != LeaderboardPhase.Ready || now.loadingMore || !now.canLoadMore) return
                mutableState.update { it.copy(loadingMore = true, failure = null) }
                load(reset = false)
            }
        }
    }

    private fun load(reset: Boolean) {
        job?.cancel()
        val asked = mutableState.value
        val offset = if (reset) 0 else asked.entries.size
        job =
            viewModelScope.launch {
                val outcome =
                    boards.page(asked.category, asked.periodKey, offset, PAGE_SIZE)
                mutableState.update { now ->
                    // The reader moved to another board or window while this was on its way.
                    if (now.category != asked.category || now.periodKey != asked.periodKey) return@update now
                    when (outcome) {
                        is Outcome.Success -> {
                            val page = outcome.value
                            val rows =
                                if (reset) {
                                    page.entries
                                } else {
                                    now.entries +
                                        page.entries.filter { row -> now.entries.none { it.position == row.position } }
                                }
                            now.copy(
                                periodKey = if (asked.category.hasPeriods) page.periodKey else now.periodKey,
                                periods = page.periods,
                                phase = LeaderboardPhase.Ready,
                                entries = rows,
                                total = page.total,
                                me = page.me,
                                loadingMore = false,
                                failure = null,
                            )
                        }

                        is Outcome.Failure -> {
                            val words = outcome.error.message
                            if (reset) {
                                now.copy(phase = LeaderboardPhase.Failed, loadingMore = false, failure = words)
                            } else {
                                now.copy(loadingMore = false, failure = words)
                            }
                        }
                    }
                }
            }
    }
}
