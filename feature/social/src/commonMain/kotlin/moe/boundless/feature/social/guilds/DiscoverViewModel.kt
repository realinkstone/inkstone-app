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
import moe.boundless.core.model.community.GuildCard
import moe.boundless.core.model.community.JoinMode
import moe.boundless.data.social.CommunityError
import moe.boundless.data.social.CommunityResult
import moe.boundless.data.social.GuildsRepository
import moe.boundless.feature.social.friends.SocialPhase

private const val QUERY_DEBOUNCE_MS = 300L

/** Discover: the listed guilds, filtered. [mode] is open or request only; the private modes are never listed. */
public data class DiscoverUiState(
    val query: String = "",
    val mode: JoinMode? = null,
    val roleplayOnly: Boolean = false,
    val language: String? = null,
    val phase: SocialPhase = SocialPhase.Loading,
    val items: List<GuildCard> = emptyList(),
    val total: Int = 0,
    val more: Boolean = false,
    val loadingMore: Boolean = false,
    val error: CommunityError? = null,
)

public sealed interface DiscoverEvent {
    public data class SetQuery(
        val text: String,
    ) : DiscoverEvent

    public data class SetMode(
        val mode: JoinMode?,
    ) : DiscoverEvent

    public data class SetRoleplayOnly(
        val on: Boolean,
    ) : DiscoverEvent

    public data class SetLanguage(
        val language: String?,
    ) : DiscoverEvent

    public data object Refresh : DiscoverEvent

    public data object LoadMore : DiscoverEvent
}

/** State holder of Discover. Typing waits a moment before it asks; an answer for filters the reader has left is dropped. */
public class DiscoverViewModel internal constructor(
    private val guilds: GuildsRepository,
) : ScreenViewModel<DiscoverUiState, DiscoverEvent>() {
    private val mutableState = MutableStateFlow(DiscoverUiState())
    override val state: StateFlow<DiscoverUiState> = mutableState.asStateFlow()

    private var job: Job? = null
    private var generation = 0

    init {
        load(reset = true, wait = false)
    }

    override fun onEvent(event: DiscoverEvent) {
        when (event) {
            is DiscoverEvent.SetQuery -> {
                if (event.text == mutableState.value.query) return
                restart { it.copy(query = event.text) }
                load(reset = true, wait = true)
            }

            is DiscoverEvent.SetMode -> {
                val mode = event.mode?.takeIf { it.canBeListed }
                if (mode == mutableState.value.mode) return
                restart { it.copy(mode = mode) }
                load(reset = true, wait = false)
            }

            is DiscoverEvent.SetRoleplayOnly -> {
                if (event.on == mutableState.value.roleplayOnly) return
                restart { it.copy(roleplayOnly = event.on) }
                load(reset = true, wait = false)
            }

            is DiscoverEvent.SetLanguage -> {
                if (event.language == mutableState.value.language) return
                restart { it.copy(language = event.language) }
                load(reset = true, wait = false)
            }

            DiscoverEvent.Refresh -> {
                restart { it }
                load(reset = true, wait = false)
            }

            DiscoverEvent.LoadMore -> {
                val now = mutableState.value
                if (now.phase != SocialPhase.Ready || now.loadingMore || !now.more) return
                mutableState.update { it.copy(loadingMore = true, error = null) }
                load(reset = false, wait = false)
            }
        }
    }

    private fun restart(change: (DiscoverUiState) -> DiscoverUiState) {
        mutableState.update {
            change(it).copy(phase = SocialPhase.Loading, items = emptyList(), total = 0, more = false, loadingMore = false, error = null)
        }
    }

    private fun load(
        reset: Boolean,
        wait: Boolean,
    ) {
        job?.cancel()
        val mine = ++generation
        val asked = mutableState.value
        val offset = if (reset) 0 else asked.items.size
        job =
            viewModelScope.launch {
                if (wait) delay(QUERY_DEBOUNCE_MS)
                val outcome = guilds.discover(asked.query, asked.mode, asked.roleplayOnly, asked.language, offset)
                mutableState.update { now ->
                    if (mine != generation) return@update now
                    when (outcome) {
                        is CommunityResult.Success -> {
                            val page = outcome.value
                            val rows =
                                if (reset) {
                                    page.items
                                } else {
                                    now.items +
                                        page.items.filter { c -> now.items.none { it.slug == c.slug } }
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
