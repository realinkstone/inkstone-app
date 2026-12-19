package moe.boundless.feature.library.tabs

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.library.AccountStreak
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.core.model.library.StatisticsSettings
import moe.boundless.core.preferences.LibraryContentPreferences
import moe.boundless.core.preferences.StatisticsPreferences
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.library.AccountStreakSource
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.feature.library.screen.whileOn
import kotlin.time.Clock

/**
 * State holder of the Stats tab: time read, streaks and habits, worked out from the reading history and the size of the library. It
 * follows them only while the tab is on screen, and names only the titles the Library's content rules show.
 */
public class StatsViewModel internal constructor(
    private val history: ReadingHistory,
    private val library: LibraryRepository,
    content: ContentAccess,
    libraryContent: LibraryContentPreferences,
    installed: InstalledSourceRepository,
    private val streaks: AccountStreakSource,
    private val dispatchers: DispatcherProvider,
    private val clock: Clock,
    private val statistics: StatisticsPreferences? = null,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) : ScreenViewModel<StatsUiState, StatsEvent>() {
    private val mutableState = MutableStateFlow(StatsUiState())
    override val state: StateFlow<StatsUiState> = mutableState.asStateFlow()

    private val started = MutableStateFlow(false)
    private val ids = IdSequence()
    private val visibility = MutableStateFlow<LibraryVisibility?>(null)

    init {
        viewModelScope.launch(dispatchers.default) {
            libraryVisibility(content, libraryContent, installed).collect { visibility.value = it }
        }
        viewModelScope.launch(dispatchers.default) {
            started
                .whileOn {
                    combine(
                        combine(
                            history.records,
                            history.totalTimeReadMs,
                            library.observeCount(),
                            visibility,
                            streaks.streak,
                        ) { r, t, n, v, a -> Inputs(r, t, n, v, a) },
                        statistics?.settings ?: flowOf(StatisticsSettings()),
                        history.readingHours,
                    ) { inputs, options, hours -> inputs.copy(options = options, hours = hours) }
                }.collect { inputs ->
                    val rule = inputs.visibility ?: return@collect
                    val next =
                        StatsMath.compute(
                            records = inputs.records,
                            totalTimeReadMs = inputs.totalMs,
                            titlesInLibrary = inputs.titles,
                            nowEpochMillis = clock.now().toEpochMilliseconds(),
                            zone = zone(),
                            isVisible = { series, record -> rule.isVisible(record.asRow()) },
                            account = inputs.account,
                            period = inputs.options.period,
                            kind = inputs.options.contentKind,
                            hours = inputs.hours,
                        )
                    val shown =
                        next.copy(
                            topTitles = next.topTitles.map { withLibraryCover(it) },
                            recap = next.recap.copy(topTitles = next.recap.topTitles.map { withLibraryCover(it) }),
                            collectEnabled = inputs.options.collectEnabled,
                            showReadingTimeEstimate = inputs.options.showReadingTimeEstimate,
                        )
                    mutableState.update { shown.copy(navRequest = it.navRequest) }
                }
        }
    }

    override fun onEvent(event: StatsEvent) {
        when (event) {
            StatsEvent.ScreenStarted -> {
                started.value = true
                // The account's streak may have moved on another device since the last look.
                viewModelScope.launch(dispatchers.default) { streaks.refresh() }
            }

            StatsEvent.ScreenStopped -> {
                started.value = false
            }

            is StatsEvent.OpenTitle -> {
                mutableState.update { it.copy(navRequest = NavRequest(ids.next(), StatsDestination.OpenSeries(event.series))) }
            }

            is StatsEvent.SetPeriod -> {
                change { it.copy(period = event.period) }
            }

            is StatsEvent.SetContentKind -> {
                change { it.copy(contentKind = event.kind) }
            }

            is StatsEvent.SetCollectEnabled -> {
                change { it.copy(collectEnabled = event.enabled) }
            }

            is StatsEvent.SetShowReadingTimeEstimate -> {
                change { it.copy(showReadingTimeEstimate = event.enabled) }
            }

            is StatsEvent.NavHandled -> {
                mutableState.update { if (it.navRequest?.id == event.id) it.copy(navRequest = null) else it }
            }
        }
    }

    private suspend fun withLibraryCover(title: RecapTitle): RecapTitle {
        val saved = library.get(title.series) ?: return title
        return title.copy(coverUrl = saved.coverUrl ?: title.coverUrl, coverHeaders = saved.imageHeaders ?: title.coverHeaders)
    }

    // A history row keeps the cover address but not the headers the source needs to serve it, so a title the library holds takes its
    // cover and headers from there; without them a cover that wants a Referer never loads.
    private suspend fun withLibraryCover(title: TopTitle): TopTitle {
        val saved = library.get(title.series) ?: return title
        return title.copy(coverUrl = saved.coverUrl ?: title.coverUrl, coverHeaders = saved.imageHeaders ?: title.coverHeaders)
    }

    private fun change(edit: (StatisticsSettings) -> StatisticsSettings) {
        viewModelScope.launch(dispatchers.default) { statistics?.update(edit) }
    }

    private data class Inputs(
        val records: List<HistoryRecord>,
        val totalMs: Long,
        val titles: Int,
        val visibility: LibraryVisibility?,
        val account: AccountStreak?,
        val options: StatisticsSettings = StatisticsSettings(),
        val hours: Map<Long, Long> = emptyMap(),
    )

    private fun HistoryRecord.asRow() =
        LibraryRow(
            series = series,
            sourceLabel = sourceLabel,
            title = title,
            titleKey = title.lowercase(),
            coverUrl = coverUrl,
            coverHeaders = null,
            contentRating = contentRating,
            status = null,
            medium = null,
            knownChapterCount = null,
            newChapterCount = 0,
            readCount = 0,
            unreadCount = 0,
            progressPermille = null,
            pinned = false,
            trackerScore = null,
            latestChapterAtEpochMillis = 0L,
            addedAtEpochMillis = 0L,
            lastReadAtEpochMillis = timestampEpochMillis,
        )
}
