package moe.boundless.feature.security.parental

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.data.content.ContentAccess

/** Whether the reading window of Parental Controls is open. Browse and Search show a closed state while it is not. */
public data class ReadingHoursUiState(
    /** False until the first answer: a tab shows its content meanwhile, so a fresh install never flashes a closed state. */
    val isOpen: Boolean = true,
)

/** The tab gates have nothing to tell the holder. */
public data object ReadingHoursEvent

/**
 * State holder of the reading-hours gate that wraps the Browse and Search tabs. It follows the content rules, which wake at each
 * edge of the window, so a tab closes at the minute the window does without leaving and coming back.
 */
public class ReadingHoursViewModel internal constructor(
    content: ContentAccess,
    dispatchers: DispatcherProvider,
) : ScreenViewModel<ReadingHoursUiState, ReadingHoursEvent>() {
    private val mutableState = MutableStateFlow(ReadingHoursUiState())
    override val state: StateFlow<ReadingHoursUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch(dispatchers.default) {
            content.rules.map { it.readingHoursOpen }.distinctUntilChanged().collect { open ->
                mutableState.value =
                    ReadingHoursUiState(open)
            }
        }
    }

    override fun onEvent(event: ReadingHoursEvent) {
        // The gate only watches.
    }
}
