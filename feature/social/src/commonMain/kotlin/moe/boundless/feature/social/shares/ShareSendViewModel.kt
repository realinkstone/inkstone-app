package moe.boundless.feature.social.shares

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.community.Person
import moe.boundless.core.model.community.SHARE_MAX_FRIENDS
import moe.boundless.core.model.community.ShareDraft
import moe.boundless.core.model.community.ShareLine
import moe.boundless.core.model.community.ShareSendResult
import moe.boundless.core.model.raisedContentRating
import moe.boundless.core.model.ratingFloor
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.social.CommunityError
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.FriendsRepository
import moe.boundless.data.social.SharesRepository
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.feature.social.friends.SocialPhase

/** One friend in the picker. */
public data class ShareFriendRow(
    val person: Person,
    val selected: Boolean,
)

/**
 * The send sheet. [friends] is the loaded list narrowed by [query]. [restricted] is set up front for a Restricted title (and
 * after the server refuses one): nothing can be sent. [result] says who got the card and who was skipped, and why.
 */
public data class ShareSendUiState(
    val phase: SocialPhase = SocialPhase.Loading,
    val draft: ShareDraft,
    val restricted: Boolean = false,
    val query: String = "",
    val friends: List<ShareFriendRow> = emptyList(),
    val more: Boolean = false,
    val loadingMore: Boolean = false,
    val selectedCount: Int = 0,
    val maxFriends: Int = SHARE_MAX_FRIENDS,
    val limitReached: Boolean = false,
    val line: ShareLine = ShareLine.MustRead,
    val canSend: Boolean = false,
    val sending: Boolean = false,
    val result: ShareSendResult? = null,
    val error: CommunityError? = null,
)

public sealed interface ShareSendEvent {
    public data class SetQuery(
        val text: String,
    ) : ShareSendEvent

    /** Selects or unselects a friend. A sixth is ignored and sets [ShareSendUiState.limitReached]. */
    public data class Toggle(
        val username: String,
    ) : ShareSendEvent

    public data class SetLine(
        val line: ShareLine,
    ) : ShareSendEvent

    public data object Send : ShareSendEvent

    public data object LoadMore : ShareSendEvent

    public data object Retry : ShareSendEvent

    public data object DismissResult : ShareSendEvent

    public data object DismissError : ShareSendEvent
}

/**
 * State holder of Share With a Friend for one title. The title's own rating is raised first by the source's rating floor and by
 * the reader's own raise of the title: Restricted shares nothing and loads nothing, Mature is sent as Mature.
 */
public class ShareSendViewModel internal constructor(
    draft: ShareDraft,
    private val friends: FriendsRepository,
    private val shares: SharesRepository,
    private val content: ContentAccess,
    private val installed: InstalledSourceRepository,
) : ScreenViewModel<ShareSendUiState, ShareSendEvent>() {
    private var draft = draft.trimmed()
    private val mutableState = MutableStateFlow(ShareSendUiState(draft = this.draft, restricted = this.draft.restricted))
    override val state: StateFlow<ShareSendUiState> = mutableState.asStateFlow()

    private var loaded = emptyList<Person>()
    private val known = HashSet<String>()
    private var searchPages = 0
    private var selected = emptyList<String>()
    private var query = ""
    private var more = false
    private var generation = 0

    init {
        if (!this.draft.restricted) {
            viewModelScope.launch {
                val rules = content.rules.first()
                val source = installed.get(draft.series.sourceId)
                val floor = raisedContentRating(source?.ratingFloor(), rules.titleFloor(draft.series))
                val effective = raisedContentRating(this@ShareSendViewModel.draft.rating, floor)
                if (effective == ContentRating.Restricted) {
                    publish { it.copy(restricted = true) }
                } else {
                    if (effective == ContentRating.Mature && this@ShareSendViewModel.draft.rating != ContentRating.Mature) {
                        this@ShareSendViewModel.draft = this@ShareSendViewModel.draft.copy(rating = ContentRating.Mature)
                        publish { it.copy(draft = this@ShareSendViewModel.draft) }
                    }
                    load(reset = true)
                }
            }
        }
    }

    override fun onEvent(event: ShareSendEvent) {
        when (event) {
            is ShareSendEvent.SetQuery -> {
                query = event.text
                publish()
                searchPages = 0
                continueSearch()
            }

            is ShareSendEvent.Toggle -> {
                toggle(event.username)
            }

            is ShareSendEvent.SetLine -> {
                mutableState.update { it.copy(line = event.line) }
            }

            ShareSendEvent.Send -> {
                send()
            }

            ShareSendEvent.LoadMore -> {
                searchPages = 0
                loadMore()
            }

            ShareSendEvent.Retry -> {
                if (mutableState.value.restricted) return
                mutableState.update { it.copy(phase = SocialPhase.Loading, error = null) }
                load(reset = true)
            }

            ShareSendEvent.DismissResult -> {
                mutableState.update { it.copy(result = null) }
            }

            ShareSendEvent.DismissError -> {
                mutableState.update { it.copy(error = null) }
            }
        }
    }

    private fun toggle(username: String) {
        if (mutableState.value.sending) return
        if (username in selected) {
            selected = selected - username
            publish(limitReached = false)
        } else if (username in known) {
            if (selected.size >= SHARE_MAX_FRIENDS) {
                publish(limitReached = true)
            } else {
                selected = selected + username
                publish(limitReached = false)
            }
        }
    }

    private fun send() {
        val now = mutableState.value
        if (!now.canSend) return
        val to = selected
        mutableState.update { it.copy(sending = true, error = null, result = null) }
        viewModelScope.launch {
            var outcome = shares.send(draft, now.line, to)
            // A source synopsis the word filter refuses is dropped and the card goes without it, once.
            val refused = (outcome as? CommunityResult.Failure)?.error as? CommunityError.Filtered
            if (refused?.field == "synopsis" && draft.synopsis.isNotEmpty()) {
                outcome = shares.send(draft.copy(synopsis = ""), now.line, to)
            }
            when (outcome) {
                is CommunityResult.Success -> {
                    val done = outcome.value.sent.toSet()
                    selected = selected.filterNot { it in done }
                    publish { it.copy(sending = false, result = outcome.value) }
                }

                is CommunityResult.Failure -> {
                    val refused = outcome.error is CommunityError.Restricted
                    publish { it.copy(sending = false, error = outcome.error, restricted = it.restricted || refused) }
                }
            }
        }
    }

    private fun loadMore() {
        if (!more || mutableState.value.loadingMore || mutableState.value.phase != SocialPhase.Ready) return
        mutableState.update { it.copy(loadingMore = true, error = null) }
        load(reset = false)
    }

    private fun load(reset: Boolean) {
        val mine = ++generation
        val offset = if (reset) 0 else loaded.size
        viewModelScope.launch {
            val outcome = friends.friends(offset)
            if (mine != generation) return@launch
            when (outcome) {
                is CommunityResult.Success -> {
                    val page = outcome.value
                    val people = page.items.map { it.person }
                    if (reset) {
                        loaded = emptyList()
                        known.clear()
                    }
                    loaded = loaded + people.filter { known.add(it.username) }
                    more = page.more
                    publish { it.copy(phase = SocialPhase.Ready, loadingMore = false, error = null) }
                    continueSearch()
                }

                is CommunityResult.Failure -> {
                    publish {
                        if (reset) {
                            it.copy(phase = SocialPhase.Failed, loadingMore = false, error = outcome.error)
                        } else {
                            it.copy(loadingMore = false, error = outcome.error)
                        }
                    }
                }
            }
        }
    }

    // A search keeps fetching only until its matches fill a screen, and for a few pages at a time; LoadMore goes on.
    private fun continueSearch() {
        if (!more || query.isBlank() || searchPages >= MAX_SEARCH_PAGES || matching().size >= SCREEN_ROWS) return
        searchPages++
        loadMore()
    }

    private fun matching(): List<Person> {
        val needle = query.trim()
        return loaded.filter {
            needle.isEmpty() || it.displayName.contains(needle, ignoreCase = true) || it.username.contains(needle, ignoreCase = true)
        }
    }

    private fun publish(
        limitReached: Boolean? = null,
        change: (ShareSendUiState) -> ShareSendUiState = { it },
    ) {
        val rows = matching().map { ShareFriendRow(it, it.username in selected) }
        mutableState.update { old ->
            val next = change(old)
            val limit = limitReached ?: (old.limitReached && selected.size >= SHARE_MAX_FRIENDS)
            next.copy(
                query = query,
                friends = rows,
                more = more,
                selectedCount = selected.size,
                limitReached = limit,
                canSend = !next.restricted && !next.sending && selected.isNotEmpty() && next.phase == SocialPhase.Ready,
            )
        }
    }

    private companion object {
        const val SCREEN_ROWS = 20
        const val MAX_SEARCH_PAGES = 10
    }
}
