package moe.boundless.feature.social.home

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.CommunityHandoff
import moe.boundless.core.common.CommunityHandoffSegment
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.community.BoardEntry
import moe.boundless.core.model.community.BoardScope
import moe.boundless.core.model.community.GuildCard
import moe.boundless.core.model.leaderboard.LeaderboardCategory
import moe.boundless.data.social.CommunityBoardsRepository
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.GuildsRepository

private const val PAGE_SIZE = 25

/**
 * State holder of the Community home. One board is shown at a time; changing the scope, category or window loads page one again,
 * and a late answer for a board the reader has left is dropped.
 */
public class CommunityHomeViewModel internal constructor(
    private val boards: CommunityBoardsRepository,
    private val guilds: GuildsRepository? = null,
    private val handoff: CommunityHandoff = CommunityHandoff(),
) : ScreenViewModel<CommunityHomeUiState, CommunityHomeEvent>() {
    private val mutableState = MutableStateFlow(CommunityHomeUiState())
    override val state: StateFlow<CommunityHomeUiState> = mutableState.asStateFlow()

    private var job: Job? = null

    // The listed guilds, kept so every page can be checked against all loaded rows; and the season the server called current.
    private var discovered = emptyList<GuildCard>()
    private var currentSeason: String? = null

    init {
        load(reset = true)
        // A link such as boundless://friends leaves its segment here; it is taken once, now or when it arrives.
        viewModelScope.launch {
            handoff.pending.collect { if (it != null) handoff.take()?.let { onEvent(CommunityHomeEvent.SelectSegment(segmentOf(it))) } }
        }
    }

    override fun onEvent(event: CommunityHomeEvent) {
        when (event) {
            is CommunityHomeEvent.SelectSegment -> {
                mutableState.update { it.copy(segment = event.segment) }
            }

            is CommunityHomeEvent.SelectScope -> {
                val now = mutableState.value
                if (event.scope == now.scope) return
                mutableState.update { fresh(it, event.scope, it.category) }
                load(reset = true)
            }

            is CommunityHomeEvent.SelectCategory -> {
                val now = mutableState.value
                if (event.category == now.category || event.category !in now.categories) return
                mutableState.update { fresh(it, it.scope, event.category) }
                load(reset = true)
            }

            is CommunityHomeEvent.SelectWindow -> {
                if (event.key == mutableState.value.windowKey) return
                mutableState.update {
                    it.copy(windowKey = event.key, phase = BoardPhase.Loading, entries = emptyList(), total = 0, me = null, error = null)
                }
                load(reset = true)
            }

            CommunityHomeEvent.Refresh -> {
                mutableState.update { it.copy(phase = if (it.entries.isEmpty()) BoardPhase.Loading else it.phase, error = null) }
                load(reset = true)
            }

            CommunityHomeEvent.LoadMore -> {
                val now = mutableState.value
                if (now.phase != BoardPhase.Ready || now.loadingMore || !now.canLoadMore) return
                mutableState.update { it.copy(loadingMore = true, error = null) }
                load(reset = false)
            }
        }
    }

    // A new scope starts clean; a category the scope cannot rank by falls back to the first one it can.
    private fun fresh(
        old: CommunityHomeUiState,
        scope: BoardScope,
        category: LeaderboardCategory,
    ): CommunityHomeUiState {
        val probe = CommunityHomeUiState(scope = scope)
        val chosen = if (probe.categories.isEmpty() || category in probe.categories) category else probe.categories.first()
        return CommunityHomeUiState(segment = old.segment, scope = scope, category = chosen)
    }

    private fun load(reset: Boolean) {
        job?.cancel()
        val asked = mutableState.value
        val offset = if (reset) 0 else asked.entries.size
        job =
            viewModelScope.launch {
                val outcome = boards.readers(asked.scope, asked.category, asked.windowKey, offset, PAGE_SIZE)
                // A guild with no points is not ranked, so the first page of this season's board also lists the guilds that exist.
                if (reset && asked.scope == BoardScope.Guilds && isCurrent(asked.windowKey)) {
                    (guilds?.discover(null, null, false, null, 0) as? CommunityResult.Success)?.value?.items?.let { discovered = it }
                }
                mutableState.update { now ->
                    // The reader moved to another board or window while this was on its way.
                    if (now.scope != asked.scope || now.category != asked.category || now.windowKey != asked.windowKey) return@update now
                    when (outcome) {
                        is CommunityResult.Success -> {
                            val page = outcome.value
                            if (asked.windowKey == null && page.periodKey != null) currentSeason = page.periodKey
                            val rows =
                                if (reset) {
                                    page.entries
                                } else {
                                    now.entries + page.entries.filter { row -> now.entries.none { it.position == row.position } }
                                }
                            now.copy(
                                windowKey = page.periodKey ?: now.windowKey,
                                periods = page.periods,
                                phase = BoardPhase.Ready,
                                entries = rows,
                                total = page.total,
                                me = page.me,
                                season = page.season,
                                startsAtMillis = page.startsAtMillis,
                                endsAtMillis = page.endsAtMillis,
                                loadingMore = false,
                                error = null,
                                unranked = unrankedFor(asked.scope, asked.windowKey, rows),
                            )
                        }

                        is CommunityResult.Failure -> {
                            if (reset) {
                                now.copy(phase = BoardPhase.Failed, loadingMore = false, error = outcome.error)
                            } else {
                                now.copy(loadingMore = false, error = outcome.error)
                            }
                        }
                    }
                }
            }
    }

    // Null is the server's default, which is the current season; so is the key it answered with.
    private fun isCurrent(windowKey: String?): Boolean = windowKey == null || windowKey == currentSeason

    private fun unrankedFor(
        scope: BoardScope,
        windowKey: String?,
        rows: List<BoardEntry>,
    ): List<GuildCard> {
        if (scope != BoardScope.Guilds || !isCurrent(windowKey)) return emptyList()
        val ranked = rows.mapNotNullTo(HashSet()) { it.slug }
        return discovered.filter { it.slug !in ranked }
    }

    private fun segmentOf(wanted: CommunityHandoffSegment): CommunitySegment =
        when (wanted) {
            CommunityHandoffSegment.Boards -> CommunitySegment.Boards
            CommunityHandoffSegment.Friends -> CommunitySegment.Friends
            CommunityHandoffSegment.Guilds -> CommunitySegment.Guilds
        }
}
