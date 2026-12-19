package moe.boundless.feature.library

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.library.CategoryOptions
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.core.preferences.LibraryUpdatePreferences
import moe.boundless.data.library.CategoryRepository
import moe.boundless.data.library.LibraryUpdateRunner
import moe.boundless.data.library.LibraryUpdateStatusStore
import moe.boundless.feature.library.update.UpdateMessages

/**
 * State holder of the Library Updates settings page (design section 5.5): the switches, the shelves a check includes, the last
 * check and the live progress, and Update All. Every switch is one atomic write to the preference store, so the background
 * schedule and the next check follow at once, and a write finishes even when the reader leaves the page. Update All runs a
 * manual check that also outlives the page, as it did in the Flutter app: the progress shows in the Library header and the
 * report is the message, shown only if the page is still there.
 */
public class LibraryUpdatesViewModel internal constructor(
    private val preferences: LibraryUpdatePreferences,
    private val statusStore: LibraryUpdateStatusStore,
    private val runner: LibraryUpdateRunner,
    private val categories: CategoryRepository,
) : ScreenViewModel<LibraryUpdatesUiState, LibraryUpdatesEvent>() {
    private val mutableState = MutableStateFlow(LibraryUpdatesUiState())
    override val state: StateFlow<LibraryUpdatesUiState> = mutableState.asStateFlow()

    private var nextMessageId = 1L
    private var checking = false

    init {
        viewModelScope.launch {
            combine(
                preferences.settings,
                statusStore.status,
                runner.progress,
                categories.summaries,
            ) { settings, status, progress, shelves ->
                LibraryUpdatesUiState(
                    isLoaded = true,
                    settings = settings,
                    lastCheck = status,
                    progress = progress,
                    categories = shelves.map { TrackedCategoryRow(it.category.id, it.category.name, it.category.trackUpdates) },
                )
            }.collect { next -> mutableState.update { next.copy(message = it.message) } }
        }
    }

    override fun onEvent(event: LibraryUpdatesEvent) {
        when (event) {
            is LibraryUpdatesEvent.SetAutoCheck -> edit { it.copy(autoCheckEnabled = event.enabled) }
            is LibraryUpdatesEvent.SetInterval -> setInterval(event.hours)
            is LibraryUpdatesEvent.SetNotify -> edit { it.copy(notifyOnNewChapters = event.enabled) }
            is LibraryUpdatesEvent.SetPerTitleNotifications -> edit { it.copy(perTitleNotifications = event.enabled) }
            is LibraryUpdatesEvent.SetHideNotificationContent -> edit { it.copy(hideNotificationContent = event.enabled) }
            is LibraryUpdatesEvent.SetSkipCompleted -> edit { it.copy(skipCompletedTitles = event.enabled) }
            is LibraryUpdatesEvent.SetSkipUnread -> edit { it.copy(skipUnreadTitles = event.enabled) }
            is LibraryUpdatesEvent.SetWifiOnly -> edit { it.copy(wifiOnly = event.enabled) }
            is LibraryUpdatesEvent.SetUnmeteredOnly -> edit { it.copy(unmeteredOnly = event.enabled) }
            is LibraryUpdatesEvent.SetSmartSkip -> edit { it.copy(smartSkip = event.enabled) }
            is LibraryUpdatesEvent.SetExcludeUncategorized -> edit { it.copy(excludeUncategorized = event.enabled) }
            is LibraryUpdatesEvent.SetCategoryTracked -> setTracked(event.id, event.tracked)
            LibraryUpdatesEvent.UpdateNow -> updateNow()
            is LibraryUpdatesEvent.MessageShown -> mutableState.update { if (it.message?.id == event.id) it.copy(message = null) else it }
        }
    }

    // A value the page does not offer is ignored: the store would turn it into the default, a change nobody asked for.
    private fun setInterval(hours: Int) {
        if (hours in LibraryUpdatesUiState.DEFAULT_INTERVAL_CHOICES) edit { it.copy(checkIntervalHours = hours) }
    }

    private fun edit(change: (LibraryUpdateSettings) -> LibraryUpdateSettings) {
        uninterrupted { preferences.update(change) }
    }

    private fun setTracked(
        id: String,
        tracked: Boolean,
    ) {
        uninterrupted {
            val shelf =
                categories.summaries
                    .first()
                    .firstOrNull { it.category.id == id }
                    ?.category
            if (shelf != null && shelf.trackUpdates != tracked) {
                val options = CategoryOptions(tracked, shelf.sortMode, shelf.sortDescending, shelf.showInLibrary)
                val written = categories.setOptions(id, options)
                if (written is Outcome.Failure) say(written.error.message, isError = true)
            }
        }
    }

    // Update All does nothing while a check runs, as the button of the Flutter page did.
    private fun updateNow() {
        if (checking || runner.progress.value.running) return
        checking = true
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val outcome = withContext(NonCancellable) { runner.run(LibraryUpdateRequest(UpdateTrigger.Manual)) }
                val message = UpdateMessages.of(outcome)
                say(message.text, message.isError)
            } finally {
                checking = false
            }
        }
    }

    // The message is for a page that is still there; a reader who left has nothing to read it.
    private fun say(
        text: String,
        isError: Boolean,
    ) {
        if (!viewModelScope.isActive) return
        val message = UserMessage(nextMessageId++, text, isError)
        mutableState.update { it.copy(message = message) }
    }

    /**
     * Starts [write] at once and lets it finish when the reader leaves the page. A write that waited to be dispatched could be
     * cancelled before it began, so a tap just before going back would be lost.
     */
    private fun uninterrupted(write: suspend () -> Unit) {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { withContext(NonCancellable) { write() } }
    }
}
