package moe.boundless.feature.social.friends

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.community.FriendReading
import moe.boundless.data.social.CommunityError
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.FriendsRepository

/** Whether the strip shows. It stays [Hidden] signed out and when no friend shares that they read the title. */
public enum class StripPhase {
    Loading,
    Ready,
    Hidden,
}

/** The friends reading a title, for the strip on its page. [total] can exceed the avatars in [friends]. */
public data class TitleFriendsStripUiState(
    val phase: StripPhase = StripPhase.Loading,
    val friends: List<FriendReading> = emptyList(),
    val total: Int = 0,
    val error: CommunityError? = null,
)

public sealed interface TitleFriendsStripEvent {
    public data object Refresh : TitleFriendsStripEvent
}

/** State holder of the friends strip of one title. A failure hides the strip: it is a bonus, never an error page. */
public class TitleFriendsStripViewModel internal constructor(
    private val titleKey: String,
    private val friends: FriendsRepository,
) : ScreenViewModel<TitleFriendsStripUiState, TitleFriendsStripEvent>() {
    private val mutableState = MutableStateFlow(TitleFriendsStripUiState())
    override val state: StateFlow<TitleFriendsStripUiState> = mutableState.asStateFlow()

    private var generation = 0

    init {
        load()
    }

    override fun onEvent(event: TitleFriendsStripEvent) {
        when (event) {
            TitleFriendsStripEvent.Refresh -> load()
        }
    }

    private fun load() {
        val mine = ++generation
        viewModelScope.launch {
            val outcome = friends.reading(titleKey)
            mutableState.update { now ->
                if (mine != generation) return@update now
                when (outcome) {
                    is CommunityResult.Success -> {
                        val readers = outcome.value
                        if (readers.friends.isEmpty() && readers.total == 0) {
                            TitleFriendsStripUiState(StripPhase.Hidden)
                        } else {
                            TitleFriendsStripUiState(StripPhase.Ready, readers.friends, readers.total)
                        }
                    }

                    is CommunityResult.Failure -> {
                        TitleFriendsStripUiState(StripPhase.Hidden, error = outcome.error)
                    }
                }
            }
        }
    }
}
