package moe.boundless.feature.social.friends

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.data.social.CommunityError
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.FriendsRepository

/** How the reader stands with another reader. */
public enum class FriendRelation {
    Stranger,
    Friend,
    RequestSent,
    RequestReceived,
    Blocked,
}

/** What an action did, for a short message. */
public enum class ProfileNotice {
    RequestSent,
    RequestCancelled,
    Accepted,
    Declined,
    Removed,
    Blocked,
    Unblocked,
    NudgeSent,
    Reported,
}

/** The buttons of another reader's profile. [relation] is null until it is known. */
public data class UserProfileActionsUiState(
    val username: String,
    val phase: SocialPhase = SocialPhase.Loading,
    val relation: FriendRelation? = null,
    val busy: Boolean = false,
    val notice: ProfileNotice? = null,
    val error: CommunityError? = null,
) {
    /** Only a friend can be nudged. */
    public val canNudge: Boolean get() = relation == FriendRelation.Friend

    /** A blocked reader can be reported too, so report is always offered once the page is ready. */
    public val canReport: Boolean get() = phase == SocialPhase.Ready
}

public sealed interface UserProfileActionsEvent {
    public data object Refresh : UserProfileActionsEvent

    public data object SendRequest : UserProfileActionsEvent

    public data object CancelRequest : UserProfileActionsEvent

    public data object Accept : UserProfileActionsEvent

    public data object Decline : UserProfileActionsEvent

    public data object Remove : UserProfileActionsEvent

    public data object Block : UserProfileActionsEvent

    public data object Unblock : UserProfileActionsEvent

    public data object Nudge : UserProfileActionsEvent

    public data class Report(
        val reason: String,
    ) : UserProfileActionsEvent

    public data object DismissNotice : UserProfileActionsEvent

    public data object DismissError : UserProfileActionsEvent
}

/**
 * State holder of the friend buttons on a profile. The server has no call that says whether two readers are friends, so the
 * profile hands over [knownFriend] and this finds the pending and blocked states from the requests and the block list.
 */
public class UserProfileActionsViewModel internal constructor(
    private val username: String,
    private val knownFriend: Boolean,
    private val friends: FriendsRepository,
) : ScreenViewModel<UserProfileActionsUiState, UserProfileActionsEvent>() {
    private val mutableState = MutableStateFlow(UserProfileActionsUiState(username))
    override val state: StateFlow<UserProfileActionsUiState> = mutableState.asStateFlow()

    init {
        load()
    }

    override fun onEvent(event: UserProfileActionsEvent) {
        when (event) {
            UserProfileActionsEvent.Refresh -> {
                mutableState.update { it.copy(phase = SocialPhase.Loading, error = null) }
                load(refresh = true)
            }

            UserProfileActionsEvent.SendRequest -> {
                act(ProfileNotice.RequestSent, FriendRelation.RequestSent) { friends.sendRequest(username) }
            }

            UserProfileActionsEvent.CancelRequest -> {
                act(ProfileNotice.RequestCancelled, FriendRelation.Stranger) { friends.cancelRequest(username) }
            }

            UserProfileActionsEvent.Accept -> {
                act(ProfileNotice.Accepted, FriendRelation.Friend) { friends.respond(username, accept = true) }
            }

            UserProfileActionsEvent.Decline -> {
                act(ProfileNotice.Declined, FriendRelation.Stranger) { friends.respond(username, accept = false) }
            }

            UserProfileActionsEvent.Remove -> {
                act(ProfileNotice.Removed, FriendRelation.Stranger) { friends.removeFriend(username) }
            }

            UserProfileActionsEvent.Block -> {
                act(ProfileNotice.Blocked, FriendRelation.Blocked) { friends.block(username) }
            }

            UserProfileActionsEvent.Unblock -> {
                act(ProfileNotice.Unblocked, FriendRelation.Stranger) { friends.unblock(username) }
            }

            UserProfileActionsEvent.Nudge -> {
                if (!mutableState.value.canNudge) return
                act(ProfileNotice.NudgeSent, null) { friends.nudge(username) }
            }

            is UserProfileActionsEvent.Report -> {
                if (event.reason.isBlank()) return
                act(ProfileNotice.Reported, null) { friends.report(username, event.reason.trim()) }
            }

            UserProfileActionsEvent.DismissNotice -> {
                mutableState.update { it.copy(notice = null) }
            }

            UserProfileActionsEvent.DismissError -> {
                mutableState.update { it.copy(error = null) }
            }
        }
    }

    private fun act(
        notice: ProfileNotice,
        becomes: FriendRelation?,
        call: suspend () -> CommunityResult<Unit>,
    ) {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val result = call()
            mutableState.update { now ->
                when (result) {
                    is CommunityResult.Success -> now.copy(busy = false, notice = notice, relation = becomes ?: now.relation)
                    is CommunityResult.Failure -> now.copy(busy = false, error = result.error)
                }
            }
        }
    }

    // The profile's hint only seeds the first answer; after that the relation held in state is the truth.
    private fun friendNow(now: UserProfileActionsUiState): Boolean =
        if (now.relation != null) now.relation == FriendRelation.Friend else knownFriend

    // Walks the reader's friends, a page at a time, until the name turns up or the list ends. Null when a page failed.
    private suspend fun inFriendsList(): Boolean? {
        var offset = 0
        repeat(MAX_FRIEND_PAGES) {
            val page = (friends.friends(offset) as? CommunityResult.Success)?.value ?: return null
            if (page.items.any { sameUser(it.person.username) }) return true
            if (!page.more || page.items.isEmpty()) return false
            offset += page.items.size
        }
        return null
    }

    private fun sameUser(other: String): Boolean = other.equals(username, ignoreCase = true)

    private fun load(refresh: Boolean = false) {
        viewModelScope.launch {
            val requests = friends.state()
            val blocks = friends.blocks()
            if (requests is CommunityResult.Failure) {
                mutableState.update { it.copy(phase = SocialPhase.Failed, error = requests.error) }
                return@launch
            }
            val s = (requests as CommunityResult.Success).value
            val blocked = (blocks as? CommunityResult.Success)?.value.orEmpty().any { sameUser(it.username) }
            val decided =
                when {
                    blocked -> FriendRelation.Blocked
                    s.incoming.any { sameUser(it.person.username) } -> FriendRelation.RequestReceived
                    s.outgoing.any { sameUser(it.person.username) } -> FriendRelation.RequestSent
                    else -> null
                }
            // Only an undecided reader needs the friends list. The page that opened this may not know (a guild's members,
            // the global board); a page that knows they are friends is trusted until a Refresh asks the list again.
            val relation =
                decided ?: run {
                    val hinted = !refresh && friendNow(mutableState.value)
                    when (if (hinted) true else inFriendsList()) {
                        true -> FriendRelation.Friend
                        false -> FriendRelation.Stranger
                        null -> mutableState.value.relation ?: if (knownFriend) FriendRelation.Friend else FriendRelation.Stranger
                    }
                }
            mutableState.update { it.copy(phase = SocialPhase.Ready, relation = relation, error = null) }
        }
    }

    private companion object {
        /** The friends cap is 500 and a page holds 12 rows, so 42 pages end the list; 45 leaves room. */
        const val MAX_FRIEND_PAGES = 45
    }
}
