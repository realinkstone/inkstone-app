package moe.boundless.feature.settings.errorlog

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.diagnostics.ErrorJournal
import moe.boundless.core.diagnostics.ErrorReport
import moe.boundless.core.diagnostics.ReportHeader
import moe.boundless.data.sources.state.InstalledSourceRepository
import kotlin.time.Clock

private const val REPORT_COPIED = "Report copied"
private const val COPY_FAILED = "Could not copy the report"
private const val SHARE_FAILED = "Could not share the error log"

/**
 * State holder of the Error Log page: the journal's entries, which are open, the clear confirmation and the report to share or
 * copy. The report is built when asked, from the entries then, under the platform's header and the installed sources.
 */
public class ErrorLogViewModel internal constructor(
    private val journal: ErrorJournal,
    private val header: ReportHeader,
    private val sources: InstalledSourceRepository,
    private val clock: Clock,
) : ScreenViewModel<ErrorLogUiState, ErrorLogEvent>() {
    private val mutableState = MutableStateFlow(ErrorLogUiState())
    override val state: StateFlow<ErrorLogUiState> = mutableState.asStateFlow()

    private val ids = IdSequence()

    init {
        viewModelScope.launch {
            journal.entries.collect { entries ->
                // An entry that left the journal is no longer open, so the set cannot grow past the log.
                mutableState.update {
                    it.copy(
                        isLoaded = true,
                        entries = entries,
                        expandedIds =
                            it.expandedIds intersect entries.mapTo(HashSet()) { e -> e.id },
                    )
                }
            }
        }
    }

    override fun onEvent(event: ErrorLogEvent) {
        when (event) {
            is ErrorLogEvent.ToggleExpanded -> {
                mutableState.update {
                    it.copy(
                        expandedIds =
                            if (event.id in
                                it.expandedIds
                            ) {
                                it.expandedIds - event.id
                            } else {
                                it.expandedIds + event.id
                            },
                    )
                }
            }

            is ErrorLogEvent.BuildReport -> {
                buildReport(event.purpose)
            }

            is ErrorLogEvent.ReportHandled -> {
                handled(event.id, event.succeeded)
            }

            ErrorLogEvent.AskClear -> {
                mutableState.update { it.copy(confirmingClear = it.entries.isNotEmpty()) }
            }

            ErrorLogEvent.DismissClear -> {
                mutableState.update { it.copy(confirmingClear = false) }
            }

            ErrorLogEvent.ConfirmClear -> {
                mutableState.update { it.copy(confirmingClear = false) }
                viewModelScope.launch { journal.clear() }
            }

            is ErrorLogEvent.MessageShown -> {
                mutableState.update { if (it.message?.id == event.id) it.copy(message = null) else it }
            }
        }
    }

    private fun buildReport(purpose: ReportPurpose) {
        if (mutableState.value.report != null) return
        viewModelScope.launch {
            val lines = header.lines() + "Sources: ${installedSources()}"
            val text = ErrorReport.of(journal.entries.value, lines, clock.now().toEpochMilliseconds())
            mutableState.update { if (it.report == null) it.copy(report = ReportRequest(ids.next(), purpose, text)) else it }
        }
    }

    private suspend fun installedSources(): String {
        val installed = runCatching { sources.installed.first() }.getOrDefault(emptyList())
        return if (installed.isEmpty()) "none" else installed.joinToString(", ") { "${it.id} ${it.version}" }
    }

    private fun handled(
        id: Long,
        succeeded: Boolean,
    ) {
        mutableState.update { current ->
            val request = current.report?.takeIf { it.id == id } ?: return@update current
            val message =
                when {
                    !succeeded -> {
                        UserMessage(
                            ids.next(),
                            if (request.purpose ==
                                ReportPurpose.Clipboard
                            ) {
                                COPY_FAILED
                            } else {
                                SHARE_FAILED
                            },
                            isError = true,
                        )
                    }

                    request.purpose == ReportPurpose.Clipboard -> {
                        UserMessage(ids.next(), REPORT_COPIED)
                    }

                    else -> {
                        current.message
                    }
                }
            current.copy(report = null, message = message)
        }
    }
}
