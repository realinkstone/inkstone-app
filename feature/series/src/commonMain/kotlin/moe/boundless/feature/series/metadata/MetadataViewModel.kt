package moe.boundless.feature.series.metadata

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.runDetached
import moe.boundless.data.metadata.MetadataRepository

private const val OFFLINE = "Could not reach the databases. Check your connection."
private const val FAILED = "Could not read the databases right now."

/**
 * State holder of the card on a series page that shows what MangaBaka knows about the title. It does its own lookup, apart from the
 * page: a slow or failing database never delays the chapters, and a title no database knows leaves the card out.
 */
public class MetadataViewModel internal constructor(
    private val metadata: MetadataRepository,
) : ScreenViewModel<MetadataUiState, MetadataEvent>() {
    private val mutableState = MutableStateFlow(MetadataUiState())
    override val state: StateFlow<MetadataUiState> = mutableState.asStateFlow()

    private var asked: MetadataEvent.Load? = null

    override fun onEvent(event: MetadataEvent) {
        when (event) {
            is MetadataEvent.Load -> {
                if (event != asked) load(event)
            }

            MetadataEvent.Retry -> {
                asked?.let(::load)
            }

            MetadataEvent.ToggleSpoilers -> {
                mutableState.update { it.withSections(showSpoilers = !it.showSpoilers) }
            }

            is MetadataEvent.ToggleExpanded -> {
                mutableState.update {
                    it.copy(
                        expanded =
                            if (event.part in
                                it.expanded
                            ) {
                                it.expanded - event.part
                            } else {
                                it.expanded + event.part
                            },
                    )
                }
            }
        }
    }

    private fun load(request: MetadataEvent.Load) {
        asked = request
        mutableState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            runDetached(onFailure = { mutableState.update { it.copy(isLoading = false, error = FAILED) } }) {
                val result = metadata.forSeries(request.titles, request.novel)
                // A newer question may have been asked while this one ran; only the latest answers the card.
                if (asked != request) return@runDetached
                mutableState.update {
                    when (result) {
                        is Outcome.Success -> {
                            it
                                .copy(
                                    isLoading = false,
                                    record = result.value,
                                    searched = true,
                                    error = null,
                                ).withSections()
                        }

                        is Outcome.Failure -> {
                            it.copy(isLoading = false, error = if (result.error is AppError.Network) OFFLINE else FAILED)
                        }
                    }
                }
            }
        }
    }
}

// The sections follow the record and the spoiler switch, so they are made again whenever either changes.
private fun MetadataUiState.withSections(showSpoilers: Boolean = this.showSpoilers): MetadataUiState =
    copy(showSpoilers = showSpoilers, sections = record?.let { buildInfoSections(it, showSpoilers) })
