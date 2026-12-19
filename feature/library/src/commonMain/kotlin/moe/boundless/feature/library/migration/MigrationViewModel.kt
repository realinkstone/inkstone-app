package moe.boundless.feature.library.migration

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.libraryKey
import moe.boundless.core.model.library.seriesOfLibraryKey
import moe.boundless.core.model.migration.MigrationMatching
import moe.boundless.core.model.migration.MigrationOptions
import moe.boundless.core.model.migration.MigrationStatus
import moe.boundless.core.model.migration.MigrationSummary
import moe.boundless.core.preferences.CustomCovers
import moe.boundless.core.preferences.MigrationPreferences
import moe.boundless.data.library.LibraryMigration
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository

/**
 * State holder of the migration page: it searches the target source for each chosen title as soon as it opens, shows every result
 * as Found, Review or Not Found, lets the reader keep or drop rows, and moves the kept ones. Leaving while it runs stops it; a
 * title not reached stays where it is.
 */
public class MigrationViewModel internal constructor(
    titleKeys: List<String>,
    private val targetId: String,
    private val runtime: SourceRuntime,
    private val migration: LibraryMigration,
    private val pages: LibraryPages,
    private val installed: InstalledSourceRepository,
    private val preferences: MigrationPreferences,
    private val errorLog: ErrorLog,
    private val dispatchers: DispatcherProvider,
    /** Narrows the titles to the ones whose own source goes by the target's name, when any do (the Library health banner). */
    private val matchTarget: Boolean = false,
    private val covers: CustomCovers? = null,
) : ScreenViewModel<MigrationUiState, MigrationEvent>() {
    private val series: List<SeriesRef> = titleKeys.mapNotNull(::seriesOfLibraryKey)
    private val mutableState = MutableStateFlow(MigrationUiState(targetName = targetId))
    override val state: StateFlow<MigrationUiState> = mutableState.asStateFlow()

    // The rows as the page lists them, with the saved titles and the matches they came from.
    private val candidates = MutableStateFlow<List<Candidate>>(emptyList())
    private var stopRequested = false
    private var job: Job? = null
    private var commitJob: Job? = null
    private lateinit var run: MigrationRun

    private class Candidate(
        val row: LibraryRow,
        val match: Match? = null,
        val status: MigrationStatus = MigrationStatus.Searching,
        val included: Boolean = false,
    ) {
        fun key(): String = libraryKey(row.series)
    }

    init {
        job = viewModelScope.launch(dispatchers.default) { start() }
    }

    override fun onEvent(event: MigrationEvent) {
        when (event) {
            MigrationEvent.Stop -> {
                stopRequested = true
            }

            is MigrationEvent.Toggle -> {
                change { list ->
                    list.map {
                        if (it.key() == event.key && it.status != MigrationStatus.NotFound &&
                            it.match?.manga != null
                        ) {
                            it.copy(included = !it.included)
                        } else {
                            it
                        }
                    }
                }
            }

            is MigrationEvent.Dismiss -> {
                change { list -> list.filterNot { it.key() == event.key } }
            }

            MigrationEvent.Move -> {
                move()
            }
        }
    }

    private suspend fun start() {
        val options = preferences.current()
        val target = installed.get(targetId)
        val name = target?.name ?: targetId
        mutableState.update { it.copy(targetName = name, options = options) }
        val rows =
            when (val read = pages.rows(series)) {
                is Outcome.Success -> {
                    narrowed(read.value, target)
                }

                is Outcome.Failure -> {
                    mutableState.update { it.copy(phase = MigrationPhase.Failed, error = read.error.message) }
                    return
                }
            }
        candidates.value = rows.map { Candidate(it) }
        publish(MigrationPhase.Searching)
        run = MigrationRun(runtime, migration, targetId, name, target?.medium, options, covers)
        val failure = run.open()
        if (failure != null) {
            mutableState.update { it.copy(phase = MigrationPhase.Failed, error = failure) }
            return
        }
        try {
            run.search(rows, isStopped = { stopRequested }) { row, match ->
                val status = MigrationRun.statusOf(match)
                change { list ->
                    list.map {
                        if (it.row.series == row.series) {
                            it.copy(match = match, status = status, included = status == MigrationStatus.Found)
                        } else {
                            it
                        }
                    }
                }
            }
            publish(if (stopRequested) MigrationPhase.Stopped else MigrationPhase.Finished)
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            errorLog.record("A migration search failed: ${e.message}", LogLevel.Error)
            publish(MigrationPhase.Stopped)
        }
    }

    /** The titles a move to [target] is plainly about, else all of them: the ordinary move off a source that no longer exists. */
    private fun narrowed(
        rows: List<LibraryRow>,
        target: InstalledSource?,
    ): List<LibraryRow> {
        if (!matchTarget || target == null) return rows
        val matching = rows.filter { MigrationMatching.sourceMatchesLabel(target.id, target.name, it.sourceLabel) }
        return matching.ifEmpty { rows }
    }

    private fun move() {
        val current = mutableState.value
        // Only a search that ended (finished or stopped) can be moved, and only once: a running one would publish over the move.
        val settled = current.phase == MigrationPhase.Finished || current.phase == MigrationPhase.Stopped
        if (!settled || commitJob?.isActive == true || current.includedCount == 0) return
        publish(MigrationPhase.Committing, committed = 0)
        commitJob =
            viewModelScope.launch(dispatchers.default) {
                var summary = MigrationSummary()
                try {
                    val todo = candidates.value.filter { it.included && it.match?.manga != null }
                    var moved = 0
                    for (batch in todo.chunked(MigrationRun.CONCURRENCY)) {
                        val prepared = batch.map { run.prepare(it.row, checkNotNull(it.match?.manga)) }
                        for ((index, candidate) in batch.withIndex()) {
                            summary = run.move(candidate.row, checkNotNull(candidate.match?.manga), prepared[index], summary)
                            moved++
                            publish(MigrationPhase.Committing, committed = moved)
                        }
                    }
                    mutableState.update { it.copy(phase = MigrationPhase.Done, summary = summary.describe(it.targetName)) }
                } catch (e: CancellationException) {
                    throw e
                } catch (
                    @Suppress("TooGenericExceptionCaught") e: Exception,
                ) {
                    errorLog.record("A migration failed: ${e.message}", LogLevel.Error)
                    mutableState.update {
                        it.copy(
                            phase = MigrationPhase.Done,
                            summary = summary.describe(it.targetName),
                            error = e.message,
                        )
                    }
                }
            }
    }

    private fun change(transform: (List<Candidate>) -> List<Candidate>) {
        candidates.update(transform)
        publish(mutableState.value.phase, mutableState.value.committed)
    }

    private fun publish(
        phase: MigrationPhase,
        committed: Int = mutableState.value.committed,
    ) {
        val list = candidates.value
        mutableState.update {
            it.copy(
                phase = phase,
                rows = list.map(::rowOf),
                total = list.size,
                committed = committed,
            )
        }
    }

    private fun rowOf(candidate: Candidate): MigrationRow {
        val manga = candidate.match?.manga
        return MigrationRow(
            key = candidate.key(),
            series = candidate.row.series,
            title = candidate.row.title,
            coverUrl = candidate.row.coverUrl,
            coverHeaders = candidate.row.coverHeaders,
            status = candidate.status,
            matchTitle = manga?.title,
            matchCoverUrl = manga?.image,
            matchCoverHeaders = manga?.headers,
            score = candidate.match?.score ?: 0.0,
            matchChapters = manga?.chapterCount,
            deepQuery = candidate.match?.deepQuery,
            included = candidate.included,
            failed = candidate.match?.failed == true,
        )
    }

    private fun Candidate.copy(
        match: Match? = this.match,
        status: MigrationStatus = this.status,
        included: Boolean = this.included,
    ): Candidate = Candidate(row, match, status, included)

    override fun onCleared() {
        stopRequested = true
        job?.cancel()
        commitJob?.cancel()
        super.onCleared()
    }
}

/** The "Migrate to" sheet: the sources the titles can move to, and the options of the next run. */
public class MigrationSetupViewModel internal constructor(
    titleKeys: List<String>,
    private val pages: LibraryPages,
    private val installed: InstalledSourceRepository,
    private val preferences: MigrationPreferences,
    private val dispatchers: DispatcherProvider,
) : ScreenViewModel<MigrationSetupUiState, MigrationSetupEvent>() {
    private val series: List<SeriesRef> = titleKeys.mapNotNull(::seriesOfLibraryKey)
    private val mutableState = MutableStateFlow(MigrationSetupUiState(titleCount = series.size))
    override val state: StateFlow<MigrationSetupUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch(dispatchers.default) {
            val rows = (pages.rows(series) as? Outcome.Success)?.value.orEmpty()
            installed.installed.collect { sources ->
                // A source is left out only when every title is already on it: a mixed selection can still move toward a source
                // some, but not all, of it is on.
                val candidates =
                    sources.filter { it.enabled }.filterNot { source ->
                        rows.isNotEmpty() &&
                            rows.all { it.series.sourceId == source.id }
                    }
                val labels = rows.map { it.sourceLabel }.toSet()
                val targets =
                    candidates
                        .map { source ->
                            MigrationTarget(
                                source.id,
                                source.name,
                                suggested = labels.any { MigrationMatching.sourceMatchesLabel(source.id, source.name, it) },
                            )
                        }.sortedByDescending { it.suggested }
                mutableState.update { it.copy(targets = targets, isLoaded = true) }
            }
        }
        viewModelScope.launch(dispatchers.default) {
            preferences.options.collect { options -> mutableState.update { it.copy(options = options) } }
        }
    }

    override fun onEvent(event: MigrationSetupEvent) {
        viewModelScope.launch(dispatchers.default) {
            preferences.update { options: MigrationOptions ->
                when (event) {
                    is MigrationSetupEvent.SetDeepSearch -> options.copy(deepSearch = event.enabled)
                    is MigrationSetupEvent.SetCarryReadProgress -> options.copy(carryReadProgress = event.enabled)
                    is MigrationSetupEvent.SetCarryHistory -> options.copy(carryHistory = event.enabled)
                    is MigrationSetupEvent.SetCarryTrackerLinks -> options.copy(carryTrackerLinks = event.enabled)
                    is MigrationSetupEvent.SetCarryCustomCover -> options.copy(carryCustomCover = event.enabled)
                }
            }
        }
    }
}
