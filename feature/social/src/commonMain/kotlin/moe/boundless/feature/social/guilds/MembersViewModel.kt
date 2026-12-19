package moe.boundless.feature.social.guilds

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.community.CommunityRules
import moe.boundless.core.model.community.GuildMember
import moe.boundless.core.model.community.Perm
import moe.boundless.core.model.community.Rank
import moe.boundless.core.model.community.ViewerState
import moe.boundless.data.social.CommunityError
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.GuildsRepository
import moe.boundless.feature.social.friends.SocialPhase

private const val QUERY_DEBOUNCE_MS = 300L

/** A member and what the reader may do to them, by the rank rules. */
public data class MemberRow(
    val member: GuildMember,
    val canChangeRank: Boolean,
    val canRemove: Boolean,
    val canBan: Boolean,
)

/** The member list of a guild. [ranks] are the ranks the reader may hand out, strictly below their own. */
public data class MembersUiState(
    val phase: SocialPhase = SocialPhase.Loading,
    val query: String = "",
    val rows: List<MemberRow> = emptyList(),
    val ranks: List<Rank> = emptyList(),
    val more: Boolean = false,
    val loadingMore: Boolean = false,
    val busy: List<String> = emptyList(),
    val error: CommunityError? = null,
)

public sealed interface MembersEvent {
    public data class SetQuery(
        val text: String,
    ) : MembersEvent

    public data object Refresh : MembersEvent

    public data object LoadMore : MembersEvent

    public data class ChangeRank(
        val username: String,
        val rankId: String,
    ) : MembersEvent

    public data class Remove(
        val username: String,
    ) : MembersEvent

    public data class Ban(
        val username: String,
    ) : MembersEvent

    public data object DismissError : MembersEvent
}

/** State holder of the member list. Who may act on whom is core's rank rule; the server checks it again. */
public class MembersViewModel internal constructor(
    private val slug: String,
    private val guilds: GuildsRepository,
) : ScreenViewModel<MembersUiState, MembersEvent>() {
    private val mutableState = MutableStateFlow(MembersUiState())
    override val state: StateFlow<MembersUiState> = mutableState.asStateFlow()

    private var viewer: ViewerState? = null
    private var job: Job? = null
    private var generation = 0

    init {
        loadAll()
    }

    override fun onEvent(event: MembersEvent) {
        when (event) {
            is MembersEvent.SetQuery -> {
                if (event.text == mutableState.value.query) return
                mutableState.update {
                    it.copy(
                        query = event.text,
                        phase = SocialPhase.Loading,
                        rows = emptyList(),
                        more = false,
                        error = null,
                    )
                }
                page(reset = true, wait = true)
            }

            MembersEvent.Refresh -> {
                mutableState.update { it.copy(phase = SocialPhase.Loading, error = null) }
                loadAll()
            }

            MembersEvent.LoadMore -> {
                val now = mutableState.value
                if (now.phase != SocialPhase.Ready || now.loadingMore || !now.more) return
                mutableState.update { it.copy(loadingMore = true, error = null) }
                page(reset = false, wait = false)
            }

            is MembersEvent.ChangeRank -> {
                val row = mutableState.value.rows.firstOrNull { it.member.person.username == event.username }
                val rank = mutableState.value.ranks.firstOrNull { it.id == event.rankId }
                if (row == null || rank == null || !row.canChangeRank) return
                act(event.username, { guilds.setMemberRank(slug, event.username, event.rankId) }) { rows ->
                    rows.map {
                        if (it.member.person.username ==
                            event.username
                        ) {
                            rowFor(it.member.copy(rankName = rank.name, position = rank.position))
                        } else {
                            it
                        }
                    }
                }
            }

            is MembersEvent.Remove -> {
                val row = mutableState.value.rows.firstOrNull { it.member.person.username == event.username }
                if (row == null || !row.canRemove) return
                act(event.username, { guilds.removeMember(slug, event.username) }) { rows ->
                    rows.filterNot {
                        it.member.person.username ==
                            event.username
                    }
                }
            }

            is MembersEvent.Ban -> {
                val row = mutableState.value.rows.firstOrNull { it.member.person.username == event.username }
                if (row == null || !row.canBan) return
                act(event.username, { guilds.banMember(slug, event.username) }) { rows ->
                    rows.filterNot {
                        it.member.person.username ==
                            event.username
                    }
                }
            }

            MembersEvent.DismissError -> {
                mutableState.update { it.copy(error = null) }
            }
        }
    }

    private fun rowFor(member: GuildMember): MemberRow {
        val v = viewer
        return MemberRow(
            member = member,
            canChangeRank = v != null && CommunityRules.canActOn(v, Perm.ManageRanks, member.position),
            canRemove = v != null && CommunityRules.canActOn(v, Perm.Kick, member.position),
            canBan = v != null && CommunityRules.canActOn(v, Perm.Ban, member.position),
        )
    }

    private fun act(
        username: String,
        call: suspend () -> CommunityResult<Unit>,
        apply: (List<MemberRow>) -> List<MemberRow>,
    ) {
        if (username in mutableState.value.busy) return
        mutableState.update { it.copy(busy = it.busy + username, error = null) }
        viewModelScope.launch {
            val result = call()
            mutableState.update { now ->
                val idle = now.copy(busy = now.busy - username)
                when (result) {
                    is CommunityResult.Success -> idle.copy(rows = apply(idle.rows))
                    is CommunityResult.Failure -> idle.copy(error = result.error)
                }
            }
        }
    }

    private fun loadAll() {
        job?.cancel()
        val mine = ++generation
        job =
            viewModelScope.launch {
                val guild = guilds.guild(slug)
                if (guild is CommunityResult.Failure) {
                    mutableState.update { if (mine == generation) it.copy(phase = SocialPhase.Failed, error = guild.error) else it }
                    return@launch
                }
                val v = (guild as CommunityResult.Success).value.viewer
                val ranks = guilds.ranks(slug)
                if (mine != generation) return@launch
                viewer = v
                val handOut = (ranks as? CommunityResult.Success)?.value?.let { CommunityRules.assignable(v, it) }.orEmpty()
                mutableState.update { it.copy(ranks = handOut) }
                fetch(reset = true, wait = false, mine = mine)
            }
    }

    private fun page(
        reset: Boolean,
        wait: Boolean,
    ) {
        job?.cancel()
        val mine = ++generation
        job = viewModelScope.launch { fetch(reset, wait, mine) }
    }

    private suspend fun fetch(
        reset: Boolean,
        wait: Boolean,
        mine: Int,
    ) {
        if (wait) delay(QUERY_DEBOUNCE_MS)
        val asked = mutableState.value
        val outcome = guilds.members(slug, asked.query, if (reset) 0 else asked.rows.size)
        mutableState.update { now ->
            if (mine != generation || now.query != asked.query) return@update now
            when (outcome) {
                is CommunityResult.Success -> {
                    val fresh = outcome.value.items.map { rowFor(it) }
                    val rows =
                        if (reset) {
                            fresh
                        } else {
                            now.rows +
                                fresh.filter { r -> now.rows.none { it.member.person.username == r.member.person.username } }
                        }
                    now.copy(phase = SocialPhase.Ready, rows = rows, more = outcome.value.more, loadingMore = false, error = null)
                }

                is CommunityResult.Failure -> {
                    if (reset) {
                        now.copy(
                            phase = SocialPhase.Failed,
                            loadingMore = false,
                            error = outcome.error,
                        )
                    } else {
                        now.copy(loadingMore = false, error = outcome.error)
                    }
                }
            }
        }
    }
}
