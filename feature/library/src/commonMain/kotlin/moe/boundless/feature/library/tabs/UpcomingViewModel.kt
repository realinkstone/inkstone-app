package moe.boundless.feature.library.tabs

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.core.model.library.UpcomingSettings
import moe.boundless.core.model.library.libraryKey
import moe.boundless.core.preferences.LibraryContentPreferences
import moe.boundless.core.preferences.UpcomingPreferences
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.library.upcoming.UpcomingReleases
import moe.boundless.data.library.upcoming.UpcomingTitle
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.feature.library.screen.whileOn
import kotlin.time.Clock

/**
 * State holder of the Upcoming tab: when the next chapter of each saved title is likely to land, read from the rhythm of the title's
 * own releases, under the settings that decide what is worth listing (see [UpcomingPlanner]). It follows the library and the
 * settings only while the tab is on screen, and hides what the Library's content rules hide.
 */
public class UpcomingViewModel internal constructor(
    private val releases: UpcomingReleases,
    private val preferences: UpcomingPreferences,
    private val pages: LibraryPages,
    content: ContentAccess,
    libraryContent: LibraryContentPreferences,
    installed: InstalledSourceRepository,
    private val dispatchers: DispatcherProvider,
    private val clock: Clock,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) : ScreenViewModel<UpcomingUiState, UpcomingEvent>() {
    private val mutableState = MutableStateFlow(UpcomingUiState())
    override val state: StateFlow<UpcomingUiState> = mutableState.asStateFlow()

    private val started = MutableStateFlow(false)
    private val ids = IdSequence()
    private val visibility = MutableStateFlow<LibraryVisibility?>(null)
    private var settings: UpcomingSettings? = null
    private var stored: List<UpcomingTitle>? = null

    init {
        viewModelScope.launch(dispatchers.default) {
            libraryVisibility(content, libraryContent, installed).collect { rule ->
                visibility.value = rule
                publish()
            }
        }
        viewModelScope.launch(dispatchers.default) {
            started.whileOn { preferences.settings }.collect { next ->
                settings = next
                publish()
            }
        }
        viewModelScope.launch(dispatchers.default) {
            // A check writes new estimates and ticks the library, so the tab follows what the checks find.
            started.whileOn { pages.changes }.collect { reload() }
        }
    }

    override fun onEvent(event: UpcomingEvent) {
        when (event) {
            UpcomingEvent.ScreenStarted -> {
                started.value = true
                viewModelScope.launch(dispatchers.default) { reload() }
            }

            UpcomingEvent.ScreenStopped -> {
                started.value = false
            }

            is UpcomingEvent.OpenTitle -> {
                request(UpcomingDestination.OpenSeries(event.series))
            }

            is UpcomingEvent.HideTitle -> {
                hide(event.series, event.title)
            }

            is UpcomingEvent.UndoHide -> {
                undo(event.id)
            }

            is UpcomingEvent.UndoDismissed -> {
                mutableState.update { if (it.undo?.id == event.id) it.copy(undo = null) else it }
            }

            UpcomingEvent.OpenSettings -> {
                request(UpcomingDestination.OpenSettings)
            }

            is UpcomingEvent.MessageShown -> {
                mutableState.update { if (it.message?.id == event.id) it.copy(message = null) else it }
            }

            is UpcomingEvent.NavHandled -> {
                mutableState.update { if (it.navRequest?.id == event.id) it.copy(navRequest = null) else it }
            }
        }
    }

    private suspend fun reload() {
        when (val read = releases.titles()) {
            is Outcome.Failure -> {}

            is Outcome.Success -> {
                stored = read.value
                publish()
            }
        }
    }

    private fun publish() {
        val titles = stored ?: return
        val current = settings ?: return
        val rule = visibility.value ?: return
        val visible = titles.filter { rule.isVisible(it.asRow()) }
        val plan = UpcomingPlanner.plan(visible, current, clock.now().toEpochMilliseconds(), zone())
        val empty =
            when {
                plan.shown > 0 -> UpcomingEmpty.None
                visible.isEmpty() -> UpcomingEmpty.NothingPredicted
                plan.beyondHorizon > 0 && plan.beyondHorizon == plan.hidden -> UpcomingEmpty.NothingSoon
                else -> UpcomingEmpty.AllHidden
            }
        mutableState.update {
            it.copy(
                isLoaded = true,
                late = plan.late,
                days = plan.days,
                stalled = plan.stalled,
                shown = plan.shown,
                hidden = plan.hidden,
                empty = empty,
            )
        }
    }

    private fun hide(
        series: SeriesRef,
        title: String,
    ) {
        viewModelScope.launch(dispatchers.default) {
            preferences.update { it.copy(hiddenTitles = it.hiddenTitles + (libraryKey(series) to title)) }
            val undo = UpcomingUndo(ids.next(), title, series)
            mutableState.update { it.copy(undo = undo) }
        }
    }

    private fun undo(id: Long) {
        val offer = mutableState.value.undo?.takeIf { it.id == id } ?: return
        viewModelScope.launch(dispatchers.default) {
            preferences.update { it.copy(hiddenTitles = it.hiddenTitles - libraryKey(offer.series)) }
            mutableState.update { it.copy(undo = null) }
        }
    }

    private fun request(destination: UpcomingDestination) {
        mutableState.update { it.copy(navRequest = NavRequest(ids.next(), destination)) }
    }

    private companion object {
        fun UpcomingTitle.asRow() =
            LibraryRow(
                series = series,
                sourceLabel = sourceLabel,
                title = title,
                titleKey = title.lowercase(),
                coverUrl = coverUrl,
                coverHeaders = coverHeaders,
                contentRating = contentRating,
                status = status,
                medium = medium,
                knownChapterCount = null,
                newChapterCount = 0,
                readCount = readCount,
                unreadCount = unreadCount,
                progressPermille = null,
                pinned = pinned,
                trackerScore = null,
                latestChapterAtEpochMillis = latestChapterAtEpochMillis,
                addedAtEpochMillis = 0L,
                lastReadAtEpochMillis = lastReadAtEpochMillis,
            )
    }
}
