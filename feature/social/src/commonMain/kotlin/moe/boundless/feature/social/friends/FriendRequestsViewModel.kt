package moe.boundless.feature.social.friends

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.community.FriendCounts
import moe.boundless.core.model.community.PersonAt
import moe.boundless.data.social.CommunityError
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.FriendsRepository

/** The requests and nudges waiting for the reader. [busy] lists the usernames an action is running for. */
public data class FriendRequestsUiState(
    val phase: SocialPhase = SocialPhase.Loading,
    val incoming: List<PersonAt> = emptyList(),
    val outgoing: List<PersonAt> = emptyList(),
    val nudges: List<PersonAt> = emptyList(),
    val counts: FriendCounts = FriendCounts(0, 0, 0),
    val busy: List<String> = emptyList(),
    val error: CommunityError? = null,
)

public sealed interface FriendRequestsEvent {
    public data object Refresh : FriendRequestsEvent

    public data class Accept(
        val username: String,
    ) : FriendRequestsEvent

    public data class Decline(
        val username: String,
    ) : FriendRequestsEvent

    public data object DeclineAll : FriendRequestsEvent

    public data class Cancel(
        val username: String,
    ) : FriendRequestsEvent

    public data object DismissError : FriendRequestsEvent
}

/** State holder of the friend requests page. */
public class FriendRequestsViewModel internal constructor(
    private val friends: FriendsRepository,
) : ScreenViewModel<FriendRequestsUiState, FriendRequestsEvent>() {
    private val mutableState = MutableStateFlow(FriendRequestsUiState())
    override val state: StateFlow<FriendRequestsUiState> = mutableState.asStateFlow()

    private var generation = 0

    init {
        load()
    }

    override fun onEvent(event: FriendRequestsEvent) {
        when (event) {
            FriendRequestsEvent.Refresh -> {
                mutableState.update {
                    val empty = it.incoming.isEmpty() && it.outgoing.isEmpty() && it.nudges.isEmpty()
                    it.copy(phase = if (empty) SocialPhase.Loading else it.phase, error = null)
                }
                load()
            }

            is FriendRequestsEvent.Accept -> {
                act(event.username, { friends.respond(event.username, accept = true) }) { s ->
                    s.copy(
                        incoming = s.incoming.without(event.username),
                        counts = s.counts.copy(friends = s.counts.friends + 1),
                    )
                }
            }

            is FriendRequestsEvent.Decline -> {
                act(
                    event.username,
                    { friends.respond(event.username, accept = false) },
                ) { it.copy(incoming = it.incoming.without(event.username)) }
            }

            FriendRequestsEvent.DeclineAll -> {
                if (mutableState.value.incoming.isEmpty()) return
                act(null, { friends.declineAll() }) { it.copy(incoming = emptyList()) }
            }

            is FriendRequestsEvent.Cancel -> {
                act(event.username, { friends.cancelRequest(event.username) }) { it.copy(outgoing = it.outgoing.without(event.username)) }
            }

            FriendRequestsEvent.DismissError -> {
                mutableState.update { it.copy(error = null) }
            }
        }
    }

    private fun List<PersonAt>.without(username: String) = filterNot { it.person.username == username }

    private fun act(
        username: String?,
        call: suspend () -> CommunityResult<Unit>,
        apply: (FriendRequestsUiState) -> FriendRequestsUiState,
    ) {
        if (username != null && username in mutableState.value.busy) return
        mutableState.update { it.copy(busy = if (username == null) it.busy else it.busy + username, error = null) }
        viewModelScope.launch {
            val result = call()
            mutableState.update { now ->
                val idle = if (username == null) now else now.copy(busy = now.busy - username)
                when (result) {
                    is CommunityResult.Success -> apply(idle)
                    is CommunityResult.Failure -> idle.copy(error = result.error)
                }
            }
        }
    }

    private fun load() {
        val mine = ++generation
        viewModelScope.launch {
            val outcome = friends.state()
            mutableState.update { now ->
                if (mine != generation) return@update now
                when (outcome) {
                    is CommunityResult.Success -> {
                        val s = outcome.value
                        now.copy(
                            phase = SocialPhase.Ready,
                            incoming = s.incoming,
                            outgoing = s.outgoing,
                            nudges = s.nudges,
                            counts = s.counts,
                            error = null,
                        )
                    }

                    is CommunityResult.Failure -> {
                        now.copy(phase = SocialPhase.Failed, error = outcome.error)
                    }
                }
            }
        }
    }
}
