package moe.boundless.feature.social.guilds

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.community.GuildRequest
import moe.boundless.data.social.CommunityError
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.GuildsRepository
import moe.boundless.data.social.RequestStatus
import moe.boundless.feature.social.friends.SocialPhase

/** The join requests of a guild, pending or history. [busy] lists the request ids an action is running for. */
public data class RequestsQueueUiState(
    val status: RequestStatus = RequestStatus.Pending,
    val phase: SocialPhase = SocialPhase.Loading,
    val items: List<GuildRequest> = emptyList(),
    val busy: List<String> = emptyList(),
    val error: CommunityError? = null,
)

public sealed interface RequestsQueueEvent {
    public data class SetStatus(
        val status: RequestStatus,
    ) : RequestsQueueEvent

    public data object Refresh : RequestsQueueEvent

    public data class Approve(
        val id: String,
    ) : RequestsQueueEvent

    /** A short reason is optional; a decline blocks a new ask for 3 days. */
    public data class Decline(
        val id: String,
        val reason: String?,
    ) : RequestsQueueEvent

    public data class Ban(
        val id: String,
    ) : RequestsQueueEvent

    public data object DismissError : RequestsQueueEvent
}

/** State holder of the requests queue. An answered request leaves the pending list at once. */
public class RequestsQueueViewModel internal constructor(
    private val slug: String,
    private val guilds: GuildsRepository,
) : ScreenViewModel<RequestsQueueUiState, RequestsQueueEvent>() {
    private val mutableState = MutableStateFlow(RequestsQueueUiState())
    override val state: StateFlow<RequestsQueueUiState> = mutableState.asStateFlow()

    private var generation = 0

    init {
        load()
    }

    override fun onEvent(event: RequestsQueueEvent) {
        when (event) {
            is RequestsQueueEvent.SetStatus -> {
                if (event.status == mutableState.value.status) return
                mutableState.update { it.copy(status = event.status, phase = SocialPhase.Loading, items = emptyList(), error = null) }
                load()
            }

            RequestsQueueEvent.Refresh -> {
                mutableState.update { it.copy(phase = SocialPhase.Loading, error = null) }
                load()
            }

            is RequestsQueueEvent.Approve -> {
                answer(event.id) { guilds.approve(slug, event.id) }
            }

            is RequestsQueueEvent.Decline -> {
                answer(event.id) { guilds.decline(slug, event.id, event.reason?.trim()?.ifEmpty { null }) }
            }

            is RequestsQueueEvent.Ban -> {
                answer(event.id) { guilds.banRequester(slug, event.id) }
            }

            RequestsQueueEvent.DismissError -> {
                mutableState.update { it.copy(error = null) }
            }
        }
    }

    private fun answer(
        id: String,
        call: suspend () -> CommunityResult<Unit>,
    ) {
        if (id in mutableState.value.busy) return
        mutableState.update { it.copy(busy = it.busy + id, error = null) }
        viewModelScope.launch {
            val result = call()
            mutableState.update { now ->
                val idle = now.copy(busy = now.busy - id)
                when (result) {
                    is CommunityResult.Success -> idle.copy(items = idle.items.filterNot { it.id == id })
                    is CommunityResult.Failure -> idle.copy(error = result.error)
                }
            }
        }
    }

    private fun load() {
        val mine = ++generation
        val asked = mutableState.value.status
        viewModelScope.launch {
            val outcome = guilds.requests(slug, asked)
            mutableState.update { now ->
                if (mine != generation || now.status != asked) return@update now
                when (outcome) {
                    is CommunityResult.Success -> now.copy(phase = SocialPhase.Ready, items = outcome.value, error = null)
                    is CommunityResult.Failure -> now.copy(phase = SocialPhase.Failed, error = outcome.error)
                }
            }
        }
    }
}
