package moe.boundless.feature.series.copies

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.core.model.catalog.CatalogCopy
import moe.boundless.core.model.catalog.ChapterMerging
import moe.boundless.core.model.catalog.SourceChapters
import moe.boundless.core.model.library.SourceBinding
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.library.LinkedSources
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.sources.catalog.CatalogStore
import moe.boundless.data.sources.http.RateLaneStatuses
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/**
 * The other sources of a title (docs/design/merged-catalogue.md): the Also Available From row and the All Sources chapter list.
 * Copies come from the merged catalogue and the Sources sheet's links at once; Find asks every other source by name and keeps what
 * is the same book by the strict rule. All Sources reads each copy's chapter list (the kept one first) and merges them by number.
 * Read marks stay per source. Everything below belongs to [lane].
 */
public class SeriesCopiesViewModel internal constructor(
    private val request: SeriesCopiesRequest,
    private val store: CatalogStore,
    private val runtime: SourceRuntime,
    installed: InstalledSourceRepository,
    content: ContentAccess,
    private val linked: LinkedSources,
    private val marks: ReadMarks,
    private val lanes: RateLaneStatuses,
    private val clock: Clock,
    dispatchers: DispatcherProvider,
) : ScreenViewModel<SeriesCopiesUiState, SeriesCopiesEvent>() {
    private val mutableState = MutableStateFlow(SeriesCopiesUiState())
    override val state: StateFlow<SeriesCopiesUiState> = mutableState.asStateFlow()

    private val lane = dispatchers.default.limitedParallelism(1)
    private val ids = IdSequence()
    private val series = request.series

    private var sources: List<InstalledSource> = emptyList()
    private var rules = ContentRules()
    private var binding: SourceBinding? = null
    private var catalogue: List<CatalogCopy> = emptyList()
    private var findJob: Job? = null
    private var mergeJob: Job? = null
    private val lists = HashMap<SeriesRef, List<SourceChapter>>()
    private val failedLists = HashSet<SeriesRef>()
    private val readBy = HashMap<SeriesRef, Set<String>>()
    private val markJobs = HashMap<SeriesRef, Job>()

    init {
        viewModelScope.launch(lane) {
            combine(installed.installed, content.rules, bindingOf()) { list, next, link -> Triple(list, next, link) }
                .collect { (list, next, link) ->
                    sources = list.distinctBy { it.id }
                    rules = next
                    binding = link
                    catalogue = store.copiesOf(series, request.title)
                    publish()
                    if (mutableState.value.scope == ChapterScope.AllSources) startMerge()
                }
        }
    }

    // A store that fails (closed, or its file gone) means no links, never a crash.
    private fun bindingOf() = linked.observeBinding(series).catch { emit(null) }

    override fun onEvent(event: SeriesCopiesEvent) {
        viewModelScope.launch(lane) {
            when (event) {
                SeriesCopiesEvent.Find -> {
                    find()
                }

                is SeriesCopiesEvent.SetScope -> {
                    if (event.scope == mutableState.value.scope) return@launch
                    mutableState.value = mutableState.value.copy(scope = event.scope)
                    if (event.scope == ChapterScope.AllSources) {
                        // A list that failed last time is asked for again.
                        failedLists.clear()
                        startMerge()
                    } else {
                        stopMerge()
                    }
                }

                is SeriesCopiesEvent.OpenCopy -> {
                    if (event.copy.isAvailable) navigate(SeriesCopiesDestination.OpenSeries(event.copy.series))
                }

                is SeriesCopiesEvent.OpenRow -> {
                    navigate(SeriesCopiesDestination.OpenChapter(event.row.chapter))
                }

                SeriesCopiesEvent.NavHandled -> {
                    mutableState.value = mutableState.value.copy(navRequest = null)
                }
            }
        }
    }

    private fun navigate(destination: SeriesCopiesDestination) {
        mutableState.value = mutableState.value.copy(navRequest = NavRequest(ids.next(), destination))
    }

    // The sources a copy may come from: switched on, not locked, not built in.
    private fun readable(): List<InstalledSource> = sources.filter { it.enabled && it.browsable && !rules.isSourceLocked(it) }

    /** Copies other than the page's own, hidden ones left out, in source order; the catalogue's and the linked ones together. */
    private fun copies(): List<SeriesCopy> {
        val order = sources.map { it.id }
        val byId = sources.associateBy { it.id }
        val open = readable().mapTo(HashSet()) { it.id }
        val out = LinkedHashMap<SeriesRef, SeriesCopy>()
        for (copy in catalogue) {
            if (copy.series == series) continue
            if (!kindMatches(copy.medium, byId[copy.series.sourceId])) continue
            val source = byId[copy.series.sourceId] ?: continue
            // A locked source is never named, and the reader's own raise of a title counts with the source's floor.
            if (rules.isSourceLocked(source)) continue
            if (rules.actionFor(copy.series, source, copy.contentRating, copy.tags) == ContentAction.Hide) continue
            out[copy.series] =
                SeriesCopy(copy.series, source.name, source.language, copy.chapterCount, copy.title, copy.series.sourceId in open)
        }
        val link = binding
        if (link != null) {
            val all = listOf(link.owner to link.ownerLabel) + link.linked.map { it.series to it.sourceLabel }
            for ((ref, label) in all) {
                if (ref == series || ref in out) continue
                val source = byId[ref.sourceId]
                if (source != null && rules.isSourceLocked(source)) continue
                out[ref] = SeriesCopy(ref, source?.name ?: label, source?.language, null, request.title, ref.sourceId in open)
            }
        }
        return out.values.sortedWith(
            compareBy({
                order.indexOf(it.series.sourceId).let { i ->
                    if (i <
                        0
                    ) {
                        Int.MAX_VALUE
                    } else {
                        i
                    }
                }
            }, { it.sourceName }),
        )
    }

    // A comic and a novel of one name are two works; a copy that does not say, or a page that does not, matches either.
    private fun kindMatches(
        medium: SourceMedium?,
        source: InstalledSource?,
    ): Boolean {
        val novel = request.novel ?: return true
        val kind = medium ?: source?.medium?.takeIf { it != SourceMedium.Both } ?: return true
        return (kind == SourceMedium.Novel) == novel
    }

    private fun find() {
        if (findJob?.isActive == true) return
        failedLists.clear()
        val others = readable().filter { it.id != series.sourceId }
        if (others.isEmpty()) {
            mutableState.value = mutableState.value.copy(found = true)
            return
        }
        mutableState.value = mutableState.value.copy(isFinding = true)
        val permits = Semaphore(MAX_PARALLEL)
        findJob =
            viewModelScope.launch(lane) {
                val jobs =
                    others.map { source ->
                        launch(lane) {
                            permits.withPermit { ask(source) }
                            catalogue = store.copiesOf(series, request.title)
                            publish()
                        }
                    }
                jobs.forEach { it.join() }
                mutableState.value = mutableState.value.copy(isFinding = false, found = true)
                if (mutableState.value.scope == ChapterScope.AllSources) startMerge()
            }
    }

    private suspend fun ask(source: InstalledSource) {
        val paused = lanes.statusOf(source.id).pausedUntil
        if (paused != null && paused > clock.now()) return
        withTimeoutOrNull(ASK_TIMEOUT) {
            val client = (runtime.clientFor(source.id) as? Outcome.Success)?.value ?: return@withTimeoutOrNull
            val page = client.search(SourceSearchQuery(title = request.title)) as? Outcome.Success ?: return@withTimeoutOrNull
            // Every result is kept; only the ones of the same book share the group key and show.
            store.record(source.id, page.value.results, source.medium)
        }
    }

    // Chapters merge only across copies in the page's own language: another language's chapter 12 is not this one's.
    private fun mergeTargets(): List<SeriesRef> {
        val own = sources.firstOrNull { it.id == series.sourceId }?.language?.lowercase()
        return listOf(series) +
            mutableState.value.copies
                .filter { it.isAvailable && (own == null || it.language == null || it.language.lowercase() == own) }
                .map { it.series }
    }

    private fun startMerge() {
        for (ref in mergeTargets()) watchMarks(ref)
        publishRows()
        if (mergeJob?.isActive == true) return
        if (mergeTargets().none { it !in lists && it !in failedLists }) return
        val permits = Semaphore(MAX_PARALLEL)
        mergeJob =
            viewModelScope.launch(lane) {
                // Copies found while lists were being read get theirs in the next pass of this same job.
                while (true) {
                    val missing = mergeTargets().filter { it !in lists && it !in failedLists }
                    if (missing.isEmpty()) break
                    for (ref in missing) watchMarks(ref)
                    missing
                        .map { ref ->
                            launch(lane) {
                                val chapters = permits.withPermit { chaptersOf(ref) }
                                if (chapters == null) failedLists += ref else lists[ref] = chapters
                                publishRows()
                            }
                        }.forEach { it.join() }
                }
            }
    }

    private fun stopMerge() {
        mergeJob?.cancel()
        mergeJob = null
        publishRows()
    }

    private suspend fun chaptersOf(ref: SeriesRef): List<SourceChapter>? =
        withTimeoutOrNull(LIST_TIMEOUT) {
            val client = (runtime.clientFor(ref.sourceId) as? Outcome.Success)?.value ?: return@withTimeoutOrNull null
            // The page just loaded its own list, so the kept copy is current; other copies are asked.
            if (ref == series) client.cachedChapters(ref.mangaId)?.takeIf { it.isNotEmpty() }?.let { return@withTimeoutOrNull it }
            when (val live = client.chapters(ref.mangaId)) {
                is Outcome.Success -> live.value
                is Outcome.Failure -> client.cachedChapters(ref.mangaId)
            }
        }

    private fun watchMarks(ref: SeriesRef) {
        if (markJobs.containsKey(ref)) return
        markJobs[ref] =
            viewModelScope.launch(lane) {
                marks.observe(ref).catch { }.collect { read ->
                    readBy[ref] = read.readChapterIds.mapTo(HashSet()) { "${ref.sourceId}:${ref.mangaId}:$it" }
                    publishRows()
                }
            }
    }

    private fun publish() {
        mutableState.value = mutableState.value.copy(isLoaded = true, copies = copies())
        mutableState.value = mutableState.value.copy(mergeCopies = mergeTargets().size - 1)
        publishRows()
    }

    private fun publishRows() {
        val now = mutableState.value
        if (now.scope != ChapterScope.AllSources) {
            mutableState.value = now.copy(rows = emptyList(), loadingLists = 0, failedLists = 0, extraChapters = 0)
            return
        }
        val targets = mergeTargets()
        val names = sources.associate { it.id to it.name }
        val ready = targets.mapNotNull { ref -> lists[ref]?.let { SourceChapters(ref, it) } }
        val merged = ChapterMerging.merge(ready, series, sources.map { it.id })
        val read = readBy.values.flatten().toSet()
        val rows =
            merged.map { row ->
                val chapter = row.main.chapter
                MergedChapterRow(
                    id = row.id,
                    chapter = ChapterRef(row.main.series, chapter.id),
                    label = chapter.name.ifBlank { "Chapter ${numberText(chapter.number) ?: ""}".trim() },
                    number = row.numberKey?.let { numberText(chapter.number) },
                    timeEpochMillis = chapter.timeEpochMillis,
                    scanlator = chapter.scanlator,
                    sourceName = names[row.main.series.sourceId] ?: row.main.series.sourceId,
                    alsoOn = row.others.map { names[it.series.sourceId] ?: it.series.sourceId }.distinct(),
                    read = ChapterMerging.isRead(row, read),
                    elsewhere = row.main.series != series,
                )
            }
        mutableState.value =
            now.copy(
                rows = rows,
                loadingLists = targets.count { it !in lists && it !in failedLists },
                failedLists = targets.count { it in failedLists },
                extraChapters = if (series in lists) rows.count { it.elsewhere } else 0,
            )
    }

    private companion object {
        const val MAX_PARALLEL = 3
        val ASK_TIMEOUT = 20.seconds
        val LIST_TIMEOUT = 45.seconds

        fun numberText(number: Double): String? {
            if (number <= 0.0 || number.isNaN() || number.isInfinite()) return null
            val thousandths = kotlin.math.round(number * 1000).toLong()
            val whole = thousandths / 1000
            val part = thousandths % 1000
            return if (part == 0L) whole.toString() else "$whole.${part.toString().padStart(3, '0').trimEnd('0')}"
        }
    }
}
