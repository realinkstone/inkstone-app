package moe.boundless.feature.social.friends

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.community.FriendSettings
import moe.boundless.core.model.community.NudgesFrom
import moe.boundless.core.model.community.Person
import moe.boundless.core.model.community.SharesFrom
import moe.boundless.data.social.CommunityError
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.FriendsRepository

/**
 * What friends may see and who may reach the reader. [draft] is what the switches show, [saved] what the server has; [dirty] says
 * they differ. [blocked] is the block list with an unblock for each.
 */
public data class FriendPrivacyUiState(
    val phase: SocialPhase = SocialPhase.Loading,
    val draft: FriendSettings? = null,
    val saved: FriendSettings? = null,
    val blocked: List<Person> = emptyList(),
    val saving: Boolean = false,
    val busy: List<String> = emptyList(),
    val error: CommunityError? = null,
) {
    public val dirty: Boolean get() = draft != null && draft != saved
}

public sealed interface FriendPrivacyEvent {
    public data object Refresh : FriendPrivacyEvent

    public data class SetShareReading(
        val on: Boolean,
    ) : FriendPrivacyEvent

    public data class SetShareStreak(
        val on: Boolean,
    ) : FriendPrivacyEvent

    public data class SetShareLastActive(
        val on: Boolean,
    ) : FriendPrivacyEvent

    public data class SetShowInFriendsReading(
        val on: Boolean,
    ) : FriendPrivacyEvent

    public data class SetNudgesFrom(
        val who: NudgesFrom,
    ) : FriendPrivacyEvent

    /** Who may send this reader title shares. */
    public data class SetSharesFrom(
        val who: SharesFrom,
    ) : FriendPrivacyEvent

    /** The site's own word for who may send requests. */
    public data class SetRequestsFrom(
        val word: String,
    ) : FriendPrivacyEvent

    public data object Save : FriendPrivacyEvent

    public data object Revert : FriendPrivacyEvent

    public data class Unblock(
        val username: String,
    ) : FriendPrivacyEvent

    public data object DismissError : FriendPrivacyEvent
}

/** State holder of the friend privacy page and its block list. */
public class FriendPrivacyViewModel internal constructor(
    private val friends: FriendsRepository,
) : ScreenViewModel<FriendPrivacyUiState, FriendPrivacyEvent>() {
    private val mutableState = MutableStateFlow(FriendPrivacyUiState())
    override val state: StateFlow<FriendPrivacyUiState> = mutableState.asStateFlow()

    private var generation = 0

    init {
        load()
    }

    override fun onEvent(event: FriendPrivacyEvent) {
        when (event) {
            FriendPrivacyEvent.Refresh -> {
                mutableState.update { it.copy(phase = SocialPhase.Loading, error = null) }
                load()
            }

            is FriendPrivacyEvent.SetShareReading -> {
                edit { it.copy(shareReading = event.on) }
            }

            is FriendPrivacyEvent.SetShareStreak -> {
                edit { it.copy(shareStreak = event.on) }
            }

            is FriendPrivacyEvent.SetShareLastActive -> {
                edit { it.copy(shareLastActive = event.on) }
            }

            is FriendPrivacyEvent.SetShowInFriendsReading -> {
                edit { it.copy(showInFriendsReading = event.on) }
            }

            is FriendPrivacyEvent.SetNudgesFrom -> {
                edit { it.copy(nudgesFrom = event.who) }
            }

            is FriendPrivacyEvent.SetSharesFrom -> {
                edit { it.copy(sharesFrom = event.who) }
            }

            is FriendPrivacyEvent.SetRequestsFrom -> {
                edit { it.copy(requestsFrom = event.word) }
            }

            FriendPrivacyEvent.Revert -> {
                mutableState.update { it.copy(draft = it.saved, error = null) }
            }

            FriendPrivacyEvent.Save -> {
                save()
            }

            is FriendPrivacyEvent.Unblock -> {
                unblock(event.username)
            }

            FriendPrivacyEvent.DismissError -> {
                mutableState.update { it.copy(error = null) }
            }
        }
    }

    private fun edit(change: (FriendSettings) -> FriendSettings) {
        mutableState.update { s -> s.draft?.let { s.copy(draft = change(it)) } ?: s }
    }

    private fun save() {
        val now = mutableState.value
        val draft = now.draft ?: return
        if (now.saving || !now.dirty) return
        mutableState.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            val result = friends.saveSettings(draft)
            mutableState.update { s ->
                when (result) {
                    is CommunityResult.Success -> {
                        s.copy(
                            saving = false,
                            saved = result.value,
                            draft =
                                if (s.draft ==
                                    draft
                                ) {
                                    result.value
                                } else {
                                    s.draft
                                },
                        )
                    }

                    is CommunityResult.Failure -> {
                        s.copy(saving = false, error = result.error)
                    }
                }
            }
        }
    }

    private fun unblock(username: String) {
        if (username in mutableState.value.busy) return
        mutableState.update { it.copy(busy = it.busy + username, error = null) }
        viewModelScope.launch {
            val result = friends.unblock(username)
            mutableState.update { s ->
                val idle = s.copy(busy = s.busy - username)
                when (result) {
                    is CommunityResult.Success -> idle.copy(blocked = idle.blocked.filterNot { it.username == username })
                    is CommunityResult.Failure -> idle.copy(error = result.error)
                }
            }
        }
    }

    private fun load() {
        val mine = ++generation
        viewModelScope.launch {
            val settings = friends.settings()
            val blocks = if (settings is CommunityResult.Success) friends.blocks() else null
            mutableState.update { now ->
                if (mine != generation) return@update now
                when (settings) {
                    is CommunityResult.Success -> {
                        now.copy(
                            phase = SocialPhase.Ready,
                            draft = settings.value,
                            saved = settings.value,
                            blocked = (blocks as? CommunityResult.Success)?.value.orEmpty(),
                            error = (blocks as? CommunityResult.Failure)?.error,
                        )
                    }

                    is CommunityResult.Failure -> {
                        now.copy(phase = SocialPhase.Failed, error = settings.error)
                    }
                }
            }
        }
    }
}
