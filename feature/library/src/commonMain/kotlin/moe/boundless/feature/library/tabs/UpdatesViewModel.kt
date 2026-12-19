package moe.boundless.feature.library.tabs

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.core.model.library.UpdatesFeedClear
import moe.boundless.core.model.library.UpdatesFeedSettings
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.preferences.LibraryContentPreferences
import moe.boundless.core.preferences.UpdatesFeedPreferences
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.LibraryUpdateRunner
import moe.boundless.data.library.LibraryUpdateStatusStore
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.feature.library.screen.LibraryTexts
import moe.boundless.feature.library.screen.whileOn
import kotlin.time.Clock

/**
 * State holder of the Updates tab: the saved titles that gained chapters since the reader last opened them, grouped by the day the
 * chapters came and newest first, with a button that checks for more. It follows the library only while the tab is on screen, and
 * hides what the Library's content rules hide.
 */
public class UpdatesViewModel internal constructor(
    private val pages: LibraryPages,
    private val runner: LibraryUpdateRunner,
    statusStore: LibraryUpdateStatusStore,
    content: ContentAccess,
    libraryContent: LibraryContentPreferences,
    installed: InstalledSourceRepository,
    private val dispatchers: DispatcherProvider,
    private val clock: Clock,
    private val feed: UpdatesFeedPreferences? = null,
    private val library: LibraryRepository? = null,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) : ScreenViewModel<UpdatesUiState, UpdatesEvent>() {
    private val mutableState = MutableStateFlow(UpdatesUiState())
    override val state: StateFlow<UpdatesUiState> = mutableState.asStateFlow()

    private val started = MutableStateFlow(false)
    private val ids = IdSequence()
    private val visibility = MutableStateFlow<LibraryVisibility?>(null)
    private var checking = false
    private val feedSettings = MutableStateFlow(UpdatesFeedSettings())
    private val clearedAt = MutableStateFlow(0L)

    // The time of the clear that the last Clear Feed replaced, which an Undo puts back.
    private var clearedBefore = 0L

    init {
        viewModelScope.launch(dispatchers.default) {
            libraryVisibility(content, libraryContent, installed, SafetySurface.UpdatesFeed).collect { rule ->
                visibility.value = rule
                if (started.value) reload()
            }
        }
        viewModelScope.launch(dispatchers.default) {
            started.whileOn { pages.changes }.collect { reload() }
        }
        feed?.let { prefs ->
            viewModelScope.launch(dispatchers.default) {
                prefs.settings.collect {
                    feedSettings.value = it
                    if (started.value) reload()
                }
            }
            viewModelScope.launch(dispatchers.default) {
                prefs.clearedAt.collect {
                    clearedAt.value = it
                    if (started.value) reload()
                }
            }
        }
        viewModelScope.launch(dispatchers.default) {
            started
                .whileOn {
                    combine(
                        runner.progress,
                        statusStore.status,
                    ) { progress, status -> progress.running to status?.atEpochMillis }
                }.collect { (running, last) -> mutableState.update { it.copy(isChecking = running, lastCheckedAtEpochMillis = last) } }
        }
    }

    override fun onEvent(event: UpdatesEvent) {
        when (event) {
            UpdatesEvent.ScreenStarted -> {
                started.value = true
                viewModelScope.launch(dispatchers.default) { reload() }
            }

            UpdatesEvent.ScreenStopped -> {
                started.value = false
            }

            UpdatesEvent.CheckNow -> {
                checkNow()
            }

            is UpdatesEvent.OpenTitle -> {
                request(UpdatesDestination.OpenSeries(event.series))
            }

            is UpdatesEvent.SetLimit -> {
                viewModelScope.launch(dispatchers.default) { feed?.update { it.copy(limit = event.limit) } }
            }

            is UpdatesEvent.SetGroupByDate -> {
                viewModelScope.launch(dispatchers.default) { feed?.update { it.copy(groupByDate = event.enabled) } }
            }

            is UpdatesEvent.ClearFeed -> {
                clearFeed(event.alsoBadges)
            }

            is UpdatesEvent.UndoClear -> {
                undoClear(event.id)
            }

            is UpdatesEvent.UndoDismissed -> {
                mutableState.update { if (it.undo?.id == event.id) it.copy(undo = null) else it }
            }

            is UpdatesEvent.MessageShown -> {
                mutableState.update { if (it.message?.id == event.id) it.copy(message = null) else it }
            }

            is UpdatesEvent.NavHandled -> {
                mutableState.update { if (it.navRequest?.id == event.id) it.copy(navRequest = null) else it }
            }
        }
    }

    private suspend fun reload() {
        val rule = visibility.value ?: return
        val settings = feedSettings.value
        val cleared = clearedAt.value
        val rows = ArrayList<LibraryRow>()
        var cursor: LibraryCursor? = null
        var rounds = 0
        while (rounds++ < MAX_PAGES) {
            val page =
                when (val read = pages.page(QUERY, cursor, PAGE_SIZE, rule)) {
                    is Outcome.Failure -> break
                    is Outcome.Success -> read.value
                }
            // Most new chapters first after the pinned titles, so a page past the first with no badge at all ends the list. A page of
            // badges the clear hides does not: fresher titles can follow it.
            val badged = page.rows.filter { it.newChapterCount > 0 }
            rows += badged.filter { UpdatesFeedClear.lists(it.latestChapterAtEpochMillis, cleared) }
            cursor = page.next
            if (cursor == null || (rounds > 1 && badged.isEmpty())) break
        }
        val listed = rows.sortedByDescending { it.latestChapterAtEpochMillis }.take(settings.limit)
        val groups =
            when {
                listed.isEmpty() -> emptyList()
                settings.groupByDate -> UpdatesGrouping.group(listed, clock.now().toEpochMilliseconds(), zone())
                else -> listOf(UpdatesGroup(null, listed))
            }
        mutableState.update {
            it.copy(isLoaded = true, groups = groups, total = listed.size, limit = settings.limit, groupByDate = settings.groupByDate)
        }
    }

    private fun checkNow() {
        if (checking) return
        checking = true
        viewModelScope.launch(dispatchers.default) {
            val outcome =
                try {
                    runner.run(CHECK)
                } finally {
                    checking = false
                }
            val message =
                when (outcome) {
                    is Outcome.Success -> UserMessage(ids.next(), LibraryTexts.updateResult(outcome.value))
                    is Outcome.Failure -> UserMessage(ids.next(), outcome.error.message, isError = true)
                }
            mutableState.update { it.copy(message = message) }
        }
    }

    // The feed empties at once: what is listed is whatever arrived after this moment. The badges are the Library's own and go only when asked;
    // they cannot be given back, so only a clear that kept them is offered with an Undo.
    private fun clearFeed(alsoBadges: Boolean) {
        viewModelScope.launch(dispatchers.default) {
            val before = clearedAt.value
            feed?.clear(clock.now().toEpochMilliseconds())
            if (alsoBadges) library?.clearAllNewChapters()
            val id = ids.next()
            val undo = if (alsoBadges || feed == null) null else UpdatesUndo(id)
            if (undo != null) clearedBefore = before
            mutableState.update { it.copy(message = UserMessage(id, LibraryTexts.FEED_CLEARED), undo = undo) }
        }
    }

    private fun undoClear(id: Long) {
        if (mutableState.value.undo?.id != id) return
        viewModelScope.launch(dispatchers.default) {
            feed?.clear(clearedBefore)
            mutableState.update { if (it.undo?.id == id) it.copy(undo = null) else it }
        }
    }

    private fun request(destination: UpdatesDestination) {
        mutableState.update { it.copy(navRequest = NavRequest(ids.next(), destination)) }
    }

    private companion object {
        const val PAGE_SIZE = 60
        const val MAX_PAGES = 20
        val QUERY = LibraryQuery(order = LibraryOrder.By(LibrarySortKey.NewChapters, descending = true))
        val CHECK = LibraryUpdateRequest(trigger = UpdateTrigger.Manual)
    }
}
