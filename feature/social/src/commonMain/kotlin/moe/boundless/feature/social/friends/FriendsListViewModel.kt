package moe.boundless.feature.social.friends

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.community.FriendRow
import moe.boundless.data.social.CommunityError
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.FriendsRepository

/** How far a list screen has got. */
public enum class SocialPhase {
    Loading,
    Ready,
    Failed,
}

/** What happened to a friend, for a short message. */
public enum class FriendNoticeKind {
    NudgeSent,
    Removed,
    Blocked,
}

public data class FriendNotice(
    val kind: FriendNoticeKind,
    val username: String,
)

/** The reader's friends, a page at a time. [busy] lists the usernames an action is running for. */
public data class FriendsListUiState(
    val phase: SocialPhase = SocialPhase.Loading,
    val items: List<FriendRow> = emptyList(),
    val total: Int = 0,
    val more: Boolean = false,
    val loadingMore: Boolean = false,
    val busy: List<String> = emptyList(),
    val notice: FriendNotice? = null,
    val error: CommunityError? = null,
)

public sealed interface FriendsListEvent {
    public data object Refresh : FriendsListEvent

    public data object LoadMore : FriendsListEvent

    public data class Nudge(
        val username: String,
    ) : FriendsListEvent

    public data class Remove(
        val username: String,
    ) : FriendsListEvent

    public data class Block(
        val username: String,
    ) : FriendsListEvent

    public data object DismissNotice : FriendsListEvent

    public data object DismissError : FriendsListEvent
}

/** State holder of the friends list. A late page for a list that was refreshed since is dropped. */
public class FriendsListViewModel internal constructor(
    private val friends: FriendsRepository,
) : ScreenViewModel<FriendsListUiState, FriendsListEvent>() {
    private val mutableState = MutableStateFlow(FriendsListUiState())
    override val state: StateFlow<FriendsListUiState> = mutableState.asStateFlow()

    private var job: Job? = null
    private var generation = 0

    init {
        load(reset = true)
    }

    override fun onEvent(event: FriendsListEvent) {
        when (event) {
            FriendsListEvent.Refresh -> {
                // Rows on screen stay while the list is read again, so a return to the page does not blank it.
                mutableState.update { it.copy(phase = if (it.items.isEmpty()) SocialPhase.Loading else it.phase, error = null) }
                load(reset = true)
            }

            FriendsListEvent.LoadMore -> {
                val now = mutableState.value
                if (now.phase != SocialPhase.Ready || now.loadingMore || !now.more) return
                mutableState.update { it.copy(loadingMore = true, error = null) }
                load(reset = false)
            }

            is FriendsListEvent.Nudge -> {
                act(event.username, FriendNoticeKind.NudgeSent, removeRow = false) { friends.nudge(event.username) }
            }

            is FriendsListEvent.Remove -> {
                act(event.username, FriendNoticeKind.Removed, removeRow = true) { friends.removeFriend(event.username) }
            }

            is FriendsListEvent.Block -> {
                act(event.username, FriendNoticeKind.Blocked, removeRow = true) { friends.block(event.username) }
            }

            FriendsListEvent.DismissNotice -> {
                mutableState.update { it.copy(notice = null) }
            }

            FriendsListEvent.DismissError -> {
                mutableState.update { it.copy(error = null) }
            }
        }
    }

    private fun act(
        username: String,
        kind: FriendNoticeKind,
        removeRow: Boolean,
        call: suspend () -> CommunityResult<Unit>,
    ) {
        if (username in mutableState.value.busy) return
        mutableState.update { it.copy(busy = it.busy + username, error = null) }
        viewModelScope.launch {
            val result = call()
            mutableState.update { now ->
                val idle = now.copy(busy = now.busy - username)
                when (result) {
                    is CommunityResult.Success -> {
                        val gone = removeRow && idle.items.any { it.person.username == username }
                        idle.copy(
                            items = if (removeRow) idle.items.filterNot { it.person.username == username } else idle.items,
                            total = if (gone) (idle.total - 1).coerceAtLeast(0) else idle.total,
                            notice = FriendNotice(kind, username),
                        )
                    }

                    is CommunityResult.Failure -> {
                        idle.copy(error = result.error)
                    }
                }
            }
        }
    }

    private fun load(reset: Boolean) {
        job?.cancel()
        val mine = ++generation
        val offset = if (reset) 0 else mutableState.value.items.size
        job =
            viewModelScope.launch {
                val outcome = friends.friends(offset)
                mutableState.update { now ->
                    if (mine != generation) return@update now
                    when (outcome) {
                        is CommunityResult.Success -> {
                            val page = outcome.value
                            val rows =
                                if (reset) {
                                    page.items
                                } else {
                                    now.items + page.items.filter { row -> now.items.none { it.person.username == row.person.username } }
                                }
                            now.copy(
                                phase = SocialPhase.Ready,
                                items = rows,
                                total = page.total,
                                more = page.more,
                                loadingMore = false,
                                error = null,
                            )
                        }

                        is CommunityResult.Failure -> {
                            if (reset) {
                                now.copy(phase = SocialPhase.Failed, loadingMore = false, error = outcome.error)
                            } else {
                                now.copy(loadingMore = false, error = outcome.error)
                            }
                        }
                    }
                }
            }
    }
}
