package moe.boundless.feature.tracking

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.libraryKey
import moe.boundless.core.model.library.seriesOfLibraryKey
import moe.boundless.core.model.tracking.RemoteLibraryItem
import moe.boundless.core.model.tracking.StatusFacts
import moe.boundless.core.model.tracking.TrackAutomationSettings
import moe.boundless.core.model.tracking.TrackEntryPatch
import moe.boundless.core.model.tracking.TrackStatusRules
import moe.boundless.core.model.tracking.TrackTitleMatch
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.preferences.TrackAutomationPreferences
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.tracking.TrackChapter
import moe.boundless.data.tracking.TrackingService
import kotlin.time.Clock

private const val SWEEP_INTERVAL_MS = 6L * 60L * 60L * 1000L
private const val RETRY_UNMATCHED_MS = 7L * 24L * 60L * 60L * 1000L
private const val SEARCH_BUDGET = 20
private const val REFRESH_BUDGET = 40
private const val SEARCH_GAP_MS = 400L
private const val PAGE_SIZE = 200
private const val SETTLE_MS = 3_000L

/** What one sweep did. */
public data class AutomationReport(
    /** Titles linked to a tracker. */
    val linked: Int = 0,
    /** Statuses moved at a tracker. */
    val statusChanged: Int = 0,
    /** Titles with no perfect match, left alone. */
    val unmatched: Int = 0,
    /** Calls a tracker refused or could not answer. */
    val failed: Int = 0,
)

/**
 * The tracker automation: Auto Link (a title with exactly one perfect match at a tracker is linked by itself) and Auto Update Status
 * (the reading status follows how far the reader is, see `TrackStatusRules`). It sweeps the whole Library when the reader switches
 * an option on, at most every six hours while the app runs, and when asked; between sweeps it follows one title as it is finished
 * or added. Nothing here ever lowers a tracker's progress, and a tracker that refuses is logged and left.
 */
public interface TrackAutomation {
    /** A sweep is running. */
    public val running: StateFlow<Boolean>

    /** What the last sweep did, or null before the first. */
    public val last: StateFlow<AutomationReport?>

    /** Starts watching: the settings, the titles the reader finishes and the titles it adds. Calling it again does nothing. */
    public fun start()

    /** A sweep now, whatever the clock says. Answers what it did; a sweep already running answers its report when it ends. */
    public suspend fun run(): AutomationReport

    /** Links every Library title that has exactly one perfect match at [tracker], whatever the Auto Link switch says. */
    public suspend fun linkMatches(tracker: TrackerId): AutomationReport
}

internal class DefaultTrackAutomation(
    private val service: TrackingService,
    private val pages: LibraryPages,
    private val library: LibraryRepository,
    private val marks: ReadMarks,
    private val history: ReadingHistory,
    private val preferences: TrackAutomationPreferences,
    private val errorLog: ErrorLog,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val settle: suspend () -> Unit = { delay(SETTLE_MS) },
    private val gap: suspend () -> Unit = { delay(SEARCH_GAP_MS) },
) : TrackAutomation {
    private val mutableRunning = MutableStateFlow(false)
    override val running: StateFlow<Boolean> = mutableRunning.asStateFlow()
    private val mutableLast = MutableStateFlow<AutomationReport?>(null)
    override val last: StateFlow<AutomationReport?> = mutableLast.asStateFlow()

    private val gate = Mutex()
    private var started = false
    private var lastSweepAt = 0L
    private val triedAt = HashMap<String, Long>()
    private val followLock = Mutex()
    private val following = LinkedHashMap<String, SeriesRef>()
    private val followWake = Channel<Unit>(Channel.CONFLATED)

    override fun start() {
        if (started) return
        started = true
        scope.launch {
            // A sweep when signed in and something is on, and at once when the reader switches something on.
            var before: TrackAutomationSettings? = null
            combine(ready(), preferences.settings) { ready, settings -> (ready && settings.anyOn) to settings }
                .distinctUntilChanged()
                .collect { (active, settings) ->
                    if (!active) return@collect
                    val was = before
                    before = settings
                    sweep(force = was != null && settings.asksMoreThan(was))
                }
        }
        scope.launch {
            // Only queued here: this flow is shared with account sync, and a slow collector fills its buffer for both.
            marks.changes.collect { change ->
                if (!change.read) return@collect
                followLock.withLock { following[libraryKey(change.series)] = change.series }
                followWake.trySend(Unit)
            }
        }
        scope.launch {
            for (wake in followWake) {
                settle()
                val batch = followLock.withLock { following.values.toList().also { following.clear() } }
                for (series in batch) followTitle(series)
            }
        }
        scope.launch {
            var known: Set<String>? = null
            library.observeSavedKeys().collect { keys ->
                val before = known
                known = keys
                if (before != null && keys.size > before.size) linkNew(keys - before)
            }
        }
    }

    override suspend fun run(): AutomationReport = sweep(force = true)

    override suspend fun linkMatches(tracker: TrackerId): AutomationReport =
        gate.withLock {
            mutableRunning.value = true
            try {
                linkTitles(tracker, allRows(), retry = true).also { mutableLast.value = it }
            } finally {
                mutableRunning.value = false
            }
        }

    private fun ready(): Flow<Boolean> = service.state.map { it.signedIn && it.loaded && !it.loadFailed }.distinctUntilChanged()

    private suspend fun sweep(force: Boolean): AutomationReport {
        if (!force && nowMs() - lastSweepAt < SWEEP_INTERVAL_MS) return mutableLast.value ?: AutomationReport()
        return gate.withLock {
            mutableRunning.value = true
            try {
                // A switch that was on before the time was kept starts its days now, so an upgrade drops nothing at once.
                preferences.update { it.stampingStatusSince(nowMs()) }
                val settings = preferences.settings.first()
                val report = if (service.state.value.signedIn && settings.anyOn) sweepAll(settings) else AutomationReport()
                lastSweepAt = nowMs()
                mutableLast.value = report
                report
            } finally {
                mutableRunning.value = false
            }
        }
    }

    private suspend fun sweepAll(settings: TrackAutomationSettings): AutomationReport {
        val rows = allRows()
        var report = AutomationReport()
        for (tracker in connected(settings.autoLink)) report = report.plus(linkTitles(tracker, rows))
        for (tracker in connected(settings.autoStatus)) report = report.plus(statusPass(tracker, rows, settings))
        return report
    }

    private fun connected(wanted: Set<TrackerId>): List<TrackerId> =
        TrackerId.entries.filter {
            it in wanted && service.state.value.connections[it]
                ?.needsReauth == false
        }

    // Auto Link

    private suspend fun linkTitles(
        tracker: TrackerId,
        rows: List<LibraryRow>,
        retry: Boolean = false,
    ): AutomationReport {
        val state = service.state.value
        val candidates =
            rows.filter { row ->
                state.linksOf(row.series).none { it.tracker == tracker.storedName } &&
                    (tracker != TrackerId.Hardcover || row.medium == SourceMedium.Novel) &&
                    (retry || nowMs() - (triedAt[triedKey(tracker, row.series)] ?: 0L) > RETRY_UNMATCHED_MS)
            }
        if (candidates.isEmpty()) return AutomationReport()
        val list = (service.remoteLibrary(tracker) as? Outcome.Success)?.value
        var budget = SEARCH_BUDGET
        var report = AutomationReport()
        for (row in rotated(candidates)) {
            // A tracker that is paused (no network, a wait it asked for) is left alone for the rest of the pass.
            if (service.isPaused(tracker)) break
            val novel = row.medium == SourceMedium.Novel
            val onList = list?.let { TrackTitleMatch.perfect(row.title, it, novel) }
            var mediaId = onList?.remoteId
            if (mediaId == null && budget > 0) {
                budget--
                gap()
                when (val found = service.search(tracker, row.title)) {
                    is Outcome.Success -> mediaId = TrackTitleMatch.perfect(row.title, found.value, novel)?.remoteId
                    is Outcome.Failure -> report = report.copy(failed = report.failed + 1)
                }
            } else if (mediaId == null) {
                continue
            }
            if (mediaId == null) {
                triedAt[triedKey(tracker, row.series)] = nowMs()
                report = report.copy(unmatched = report.unmatched + 1)
                continue
            }
            report = report.plus(bindTitle(tracker, row.series, mediaId))
        }
        return report
    }

    private suspend fun bindTitle(
        tracker: TrackerId,
        series: SeriesRef,
        mediaId: String,
    ): AutomationReport =
        when (val bound = service.bind(series, tracker, mediaId, progressOf(series))) {
            is Outcome.Success -> {
                AutomationReport(linked = 1)
            }

            is Outcome.Failure -> {
                errorLog.record(
                    "Auto Link could not link ${series.mangaId} to ${tracker.displayName}: ${bound.error.message}",
                    LogLevel.Warning,
                )
                AutomationReport(failed = 1)
            }
        }

    /**
     * The one chapter the title's furthest read stands for, so a bind creates the entry at the right progress. History holds every
     * chapter opened, so only one marked read counts: a tracker never goes back, and a peek at the newest chapter would stay there.
     */
    private suspend fun progressOf(series: SeriesRef): List<TrackChapter> {
        val read = marks.observe(series).first().readChapterIds
        val furthest =
            history
                .recordsFor(series)
                .filter { it.chapterId in read }
                .mapNotNull { it.chapterNumber }
                .maxOrNull() ?: return emptyList()
        return if (furthest >= 1.0) listOf(TrackChapter("auto-link", furthest, isRead = true)) else emptyList()
    }

    // Auto Update Status

    private suspend fun statusPass(
        tracker: TrackerId,
        rows: List<LibraryRow>,
        settings: TrackAutomationSettings,
    ): AutomationReport {
        val byKey = rows.associateBy { libraryKey(it.series) }
        var refreshes = REFRESH_BUDGET
        var report = AutomationReport()
        for (link in service.state.value.links
            .filter { it.tracker == tracker.storedName }) {
            if (service.isPaused(tracker)) break
            val row = byKey[libraryKey(link.series)] ?: continue
            val known = service.state.value.entryOf(row.series, tracker)
            if (known == null) {
                if (refreshes <= 0) continue
                refreshes--
            }
            report = report.plus(settleStatus(row, tracker, settings))
        }
        return report
    }

    private suspend fun settleStatus(
        row: LibraryRow,
        tracker: TrackerId,
        settings: TrackAutomationSettings,
        justRead: Boolean = false,
    ): AutomationReport {
        var entry = service.state.value.entryOf(row.series, tracker)
        if (entry == null) {
            service.refresh(row.series)
            entry = service.state.value.entryOf(row.series, tracker)
        }
        if (entry == null || !entry.onList) return AutomationReport()
        val facts =
            StatusFacts(
                current = entry.status,
                readCount = row.readCount,
                totalChapters = row.knownChapterCount,
                publicationCompleted = row.sourceStatus == MangaStatus.Completed,
                lastReadAtEpochMillis = row.lastReadAtEpochMillis,
                nowEpochMillis = nowMs(),
                dropAfterDays = settings.dropAfterDays,
                supported = tracker.statuses,
                // Unknown counts as now: the first sweep after an upgrade, or a read that beats it, never drops.
                statusOnSinceEpochMillis = settings.statusSince(tracker) ?: nowMs(),
                justRead = justRead,
            )
        val wanted = TrackStatusRules.decide(facts) ?: return AutomationReport()
        return when (val done = service.update(row.series, tracker, TrackEntryPatch(status = wanted))) {
            is Outcome.Success -> {
                AutomationReport(statusChanged = 1)
            }

            is Outcome.Failure -> {
                errorLog.record("Auto Update Status could not update ${tracker.displayName}: ${done.error.message}", LogLevel.Warning)
                AutomationReport(failed = 1)
            }
        }
    }

    // Between sweeps

    /**
     * A chapter was finished: the status of this one title follows, once the read mark and the tracker's progress have settled. It
     * waits for a running sweep, so the two never write the same entry at once.
     */
    private suspend fun followTitle(series: SeriesRef) {
        val settings = preferences.settings.first()
        val trackers =
            connected(settings.autoStatus).filter { t ->
                service.state.value
                    .linksOf(series)
                    .any { it.tracker == t.storedName }
            }
        if (trackers.isEmpty()) return
        val row = (pages.rows(listOf(series)) as? Outcome.Success)?.value?.firstOrNull() ?: return
        gate.withLock { for (tracker in trackers) settleStatus(row, tracker, settings, justRead = true) }
    }

    /** Whether [this] switches on something [before] did not, or moves Drop After while a status is followed. */
    private fun TrackAutomationSettings.asksMoreThan(before: TrackAutomationSettings): Boolean =
        (autoLink - before.autoLink).isNotEmpty() ||
            (autoStatus - before.autoStatus).isNotEmpty() ||
            (dropAfterDays != before.dropAfterDays && autoStatus.isNotEmpty())

    /** Titles just added: each is linked at every tracker with Auto Link on. */
    private suspend fun linkNew(keys: Set<String>) {
        val settings = preferences.settings.first()
        val trackers = connected(settings.autoLink)
        if (trackers.isEmpty() || !service.state.value.signedIn) return
        settle()
        val rows =
            (pages.rows(keys.mapNotNull(::seriesOfLibraryKey)) as? Outcome.Success)?.value.orEmpty()
        if (rows.isEmpty()) return
        gate.withLock {
            var report = mutableLast.value ?: AutomationReport()
            for (tracker in trackers) report = report.plus(linkTitles(tracker, rows))
            mutableLast.value = report
        }
    }

    private suspend fun allRows(): List<LibraryRow> {
        val rows = ArrayList<LibraryRow>()
        var cursor: LibraryCursor? = null
        do {
            val page = (pages.page(LibraryQuery(), cursor, PAGE_SIZE) as? Outcome.Success)?.value ?: break
            rows += page.rows
            cursor = page.next
        } while (cursor != null)
        return rows.distinctBy { libraryKey(it.series) }
    }

    /**
     * [rows] from a start that moves each sweep window. Unmatched titles are only remembered while the app runs, so without this a
     * relaunch spends the search budget on the same first titles every time and never reaches the rest.
     */
    private fun rotated(rows: List<LibraryRow>): List<LibraryRow> {
        if (rows.size <= SEARCH_BUDGET) return rows
        val start = ((nowMs() / SWEEP_INTERVAL_MS) * SEARCH_BUDGET % rows.size).toInt()
        return rows.drop(start) + rows.take(start)
    }

    private fun triedKey(
        tracker: TrackerId,
        series: SeriesRef,
    ): String = "${tracker.storedName}|${libraryKey(series)}"

    private fun nowMs(): Long = clock.now().toEpochMilliseconds()

    private fun AutomationReport.plus(other: AutomationReport): AutomationReport =
        AutomationReport(linked + other.linked, statusChanged + other.statusChanged, unmatched + other.unmatched, failed + other.failed)
}
