package moe.boundless.feature.social.guilds

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.community.SeasonResult
import moe.boundless.data.social.CommunityBoardsRepository
import moe.boundless.data.social.CommunityResult

/** Remembers the last season the reader was shown, so the ended screen comes once per season. */
public interface SeasonSeenStore {
    public suspend fun lastSeen(): String?

    public suspend fun markSeen(season: String)
}

/** Keeps the mark for the life of the app only. Apps bind a durable store over the preferences. */
public class MemorySeasonSeenStore : SeasonSeenStore {
    private var seen: String? = null

    override suspend fun lastSeen(): String? = seen

    override suspend fun markSeen(season: String) {
        seen = season
    }
}

/** Whether the season ended screen shows. */
public enum class SeasonPhase {
    Loading,
    Show,
    Hidden,
}

/** The season that just ended. [result] is set only while [phase] is [SeasonPhase.Show]. */
public data class SeasonEndedUiState(
    val phase: SeasonPhase = SeasonPhase.Loading,
    val result: SeasonResult? = null,
)

public sealed interface SeasonEndedEvent {
    /** Closes the screen and remembers the season. */
    public data object Dismiss : SeasonEndedEvent

    public data object Refresh : SeasonEndedEvent
}

/**
 * State holder of the season ended screen. It shows once per season: a season already marked seen, no finished season yet, and a
 * failed call all leave it hidden, because this screen is never worth an error page.
 */
public class SeasonEndedViewModel internal constructor(
    private val boards: CommunityBoardsRepository,
    private val seen: SeasonSeenStore,
) : ScreenViewModel<SeasonEndedUiState, SeasonEndedEvent>() {
    private val mutableState = MutableStateFlow(SeasonEndedUiState())
    override val state: StateFlow<SeasonEndedUiState> = mutableState.asStateFlow()

    init {
        load()
    }

    @OptIn(DelicateCoroutinesApi::class)
    override fun onEvent(event: SeasonEndedEvent) {
        when (event) {
            SeasonEndedEvent.Dismiss -> {
                val season = mutableState.value.result?.season
                mutableState.update { SeasonEndedUiState(SeasonPhase.Hidden) }
                // Atomic and uncancellable: the mark is written even when the screen goes and clears this holder at once.
                if (season != null) {
                    viewModelScope.launch(start = CoroutineStart.ATOMIC) { withContext(NonCancellable) { seen.markSeen(season) } }
                }
            }

            SeasonEndedEvent.Refresh -> {
                mutableState.update { SeasonEndedUiState() }
                load()
            }
        }
    }

    private fun load() {
        viewModelScope.launch {
            val outcome = boards.lastSeason()
            val result = (outcome as? CommunityResult.Success)?.value
            // A season nobody scored in has no winners and nothing of the reader's: there is nothing to show.
            val worth = result != null && (result.winners.isNotEmpty() || result.mine != null)
            val show = result != null && worth && result.season != seen.lastSeen()
            mutableState.update { if (show) SeasonEndedUiState(SeasonPhase.Show, result) else SeasonEndedUiState(SeasonPhase.Hidden) }
        }
    }
}
