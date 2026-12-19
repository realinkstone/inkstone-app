package moe.boundless.feature.shell.widgets

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.runDetached
import moe.boundless.core.model.design.AccentPalette
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.security.SafetyLens
import moe.boundless.core.preferences.AppearancePreferences
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.library.AccountStreakSource
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.feature.shell.recordsEvery
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/**
 * Keeps the widgets in step with the app (the Flutter `HomeWidgetSyncService`): the history, the Library's new chapters, Source Safety
 * and the accent are followed, and a snapshot goes to the [WidgetPublisher] a moment after the last change. A reader that saves its
 * place every few seconds does not wake the platform each time: only a snapshot that differs from the one before is published.
 */
public class WidgetSnapshotService internal constructor(
    private val history: ReadingHistory,
    private val pages: LibraryPages,
    private val content: ContentAccess,
    private val installed: InstalledSourceRepository,
    private val appearance: AppearancePreferences,
    private val publisher: WidgetPublisher,
    private val clock: Clock,
    dispatchers: DispatcherProvider,
    private val errorLog: ErrorLog,
    private val streaks: AccountStreakSource,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
    /** Whether App Lock is on: the titles then stay inside the app (`WidgetSnapshots.behindLock`). */
    private val locked: Flow<Boolean> = flowOf(false),
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)
    private var started = false

    /** Starts following. A second call does nothing. */
    @OptIn(FlowPreview::class)
    public fun start() {
        if (started) return
        started = true
        scope.launch {
            // A failure is told to the Error Log: a service that stops quietly leaves the widgets on their empty look for good.
            runDetached(onFailure = { errorLog.record("The widgets could not be updated: ${it.message ?: it}", LogLevel.Warning) }) {
                val lens =
                    combine(
                        content.rules,
                        installed.installed,
                    ) { rules, sources -> SafetyLens.of(rules, sources) }.distinctUntilChanged()
                val palette = appearance.settings.map(::paletteOf).distinctUntilChanged()
                val rows =
                    pages.changes
                        .onStart { emit(Unit) }
                        .debounce(ROWS_QUIET)
                        .map { libraryRows() }
                combine(
                    history.recordsEvery(HISTORY_GAP),
                    rows,
                    lens,
                    palette,
                    // The account streak again at each local midnight, so the whole snapshot is made again for the new day.
                    combine(streaks.streak, newDays(), history.readingHours) { account, _, hours -> account to hours },
                ) { records, updated, safety, accent, (account, hours) ->
                    WidgetSnapshots.of(records, updated, safety, accent, zone(), clock.now().toEpochMilliseconds(), account, hours)
                }.combine(locked.distinctUntilChanged()) { snapshot, lockOn ->
                    if (lockOn) WidgetSnapshots.behindLock(snapshot) else snapshot
                }.debounce(QUIET)
                    .distinctUntilChanged()
                    .collect { publisher.publish(it) }
            }
        }
    }

    // Ticks at each local midnight (read again each minute, so a changed zone or clock is caught): the streak and "read today" in the
    // snapshot belong to a day, and nothing else changes at midnight.
    private fun newDays(): Flow<Int> =
        flow {
            var last: Int? = null
            while (true) {
                val day = ReadingDayKey.of(clock.now().toEpochMilliseconds(), zone())
                if (day != last) {
                    last = day
                    emit(day)
                }
                delay(DAY_CHECK)
            }
        }

    // The Library rows, those with the most new chapters first. The snapshot picks the updates from them and the titles for the system's
    // search, and applies the rule that hides titles, because it sees the whole lens.
    private suspend fun libraryRows(): List<LibraryRow> =
        try {
            val query = LibraryQuery(order = LibraryOrder.By(LibrarySortKey.NewChapters, descending = true))
            val page = pages.page(query, after = null, limit = ROW_LIMIT)
            (page as? Outcome.Success)
                ?.value
                ?.rows
                .orEmpty()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            // The streak and the title in progress do not wait on the Library's new chapters: without them the widgets still have those.
            errorLog.record("The widgets could not read the Library's new chapters: ${failure.message ?: failure}", LogLevel.Warning)
            emptyList()
        }

    // The widgets draw Mint: one accent colour, sent as flat stops so the file keeps its shape.
    private fun paletteOf(settings: AppearanceSettings): AccentPalette {
        val tint = AccentPalettes.mintTint(settings.accentId)
        return AccentPalettes.boundless.copy(tint = tint, brand = List(4) { tint }, accent = List(2) { tint })
    }

    private companion object {
        val QUIET = 2.seconds
        val ROWS_QUIET = 1.seconds
        val HISTORY_GAP = 5.seconds
        const val ROW_LIMIT = 300
        val DAY_CHECK = 60.seconds
    }
}

/** The calendar day of a moment in a zone, as a number that changes at the zone's midnight. */
internal object ReadingDayKey {
    fun of(
        epochMillis: Long,
        zone: TimeZone,
    ): Int =
        kotlin.time.Instant
            .fromEpochMilliseconds(epochMillis)
            .toLocalDateTime(zone)
            .date
            .toEpochDays()
            .toInt()
}
