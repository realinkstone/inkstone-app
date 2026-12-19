package moe.boundless.feature.settings.permissions

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenViewModel

/**
 * State holder of the Permissions page: what the system says about each permission the app uses, a summary of how many need the
 * reader, and the two things a row can do, show the system's question or open the system's settings. It reads again when the page
 * opens, when the app comes back to the front and after every question, so the rows follow what the reader changed in the settings.
 */
public class PermissionsViewModel internal constructor(
    private val platform: PermissionsPlatform,
) : ScreenViewModel<PermissionsUiState, PermissionsEvent>() {
    private val mutableState = MutableStateFlow(PermissionsUiState())
    override val state: StateFlow<PermissionsUiState> = mutableState.asStateFlow()

    // Reads can overlap (a return from the settings during a question). Only the one that started last may publish.
    private var reads = 0

    init {
        refresh()
    }

    override fun onEvent(event: PermissionsEvent) {
        when (event) {
            is PermissionsEvent.Request -> {
                request(event.id)
            }

            is PermissionsEvent.OpenSettings -> {
                platform.openSettings(event.id)
            }

            PermissionsEvent.Resumed -> {
                refresh()
            }
        }
    }

    private fun refresh() {
        val read = ++reads
        viewModelScope.launch {
            val items = PermissionRules.items(platform.check())
            if (read == reads) {
                mutableState.update { it.copy(isLoaded = true, items = items, attention = PermissionRules.attention(items)) }
            }
        }
    }

    private fun request(id: PermissionId) {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                platform.request(id)
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
            refresh()
        }
    }
}
