package moe.boundless.feature.series.chapters

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import moe.boundless.core.common.AppError
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.UserMessage
import moe.boundless.core.common.toScreenError
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceManga
import moe.boundless.data.sources.runtime.SourceClient
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.feature.series.SeriesPhase
import kotlin.coroutines.CoroutineContext

/** What a load asks the source for. */
internal enum class LoadKind {
    /** Nothing is shown yet: details and chapters, and a failure of the details is the whole screen. */
    First,

    /** A pull to refresh over what is shown: a failure of the details keeps the page and says so in a message. */
    Refresh,

    /** The retry of a chapter list that failed under a page that is shown. */
    ChaptersOnly,
}

/**
 * Everything the series page asks of its source: the details and the chapters together, and the rounds of release date calls
 * after the list. It writes what comes back into the [page] and calls [publish], all on [lane], so the page needs no lock.
 * A newer load makes the answer of an older one stale, and a stale answer is dropped. [onListed] is told each time a chapter
 * list has been taken into the page, before the state is published. A source that cannot be reached does not leave a title with
 * downloads a failed page: the page shows the chapters saved on this device and says so.
 */
internal class SeriesLoader(
    private val series: SeriesRef,
    private val runtime: SourceRuntime,
    private val page: SeriesPage,
    private val ids: IdSequence,
    private val scope: CoroutineScope,
    private val lane: CoroutineContext,
    private val onListed: () -> Unit,
    private val publish: () -> Unit,
    /** What this device holds of the title, for a source that cannot be reached. Null when it holds no chapter. */
    private val offline: suspend () -> OfflineTitle? = { null },
    /** The header this device can draw with no details kept: the library's copy of the title, or what its downloads kept. */
    private val heldHeader: suspend () -> SourceManga? = { null },
) {
    private var generation = 0
    private var loadJob: Job? = null
    private var datesJob: Job? = null
    private var datesDone = false
    private var client: SourceClient? = null

    /** A load is in flight. */
    val isRunning: Boolean get() = loadJob?.isActive == true

    /** Starts a load of [kind], ending whatever ran before. The caller publishes the state it leaves. */
    fun start(kind: LoadKind) {
        stop()
        when (kind) {
            LoadKind.First -> page.beginFirst()
            LoadKind.Refresh -> page.beginRefresh()
            LoadKind.ChaptersOnly -> page.beginChapters()
        }
        val token = generation
        loadJob = scope.launch(lane) { load(kind, token) }
    }

    /** Ends the load and the date rounds, and makes a late answer of either stale. */
    fun stop() {
        generation += 1
        loadJob?.cancel()
        stopDates()
        datesDone = false
        client = null
    }

    /** Starts the rounds of release date calls once the list is shown. They end with the source, the cap or the screen. */
    fun startDates() {
        val source = client ?: return
        if (datesDone || datesJob?.isActive == true || page.phase != SeriesPhase.Ready || !page.hasChapters) return
        val token = generation
        page.fillingDates = true
        datesJob =
            scope.launch(lane) {
                fillDates(source, token)
                if (token == generation) {
                    datesDone = true
                    page.fillingDates = false
                    publish()
                }
            }
    }

    /** Pauses the rounds while the page shows no list. */
    fun stopDates() {
        datesJob?.cancel()
        datesJob = null
        page.fillingDates = false
    }

    private suspend fun load(
        kind: LoadKind,
        token: Int,
    ) {
        when (val loaded = runtime.clientFor(series.sourceId)) {
            is Outcome.Failure -> {
                if (kind == LoadKind.ChaptersOnly) chaptersFailed(token, loaded.error) else detailsFailed(token, loaded.error)
            }

            is Outcome.Success -> {
                if (token != generation) return
                client = loaded.value
                if (kind == LoadKind.ChaptersOnly) {
                    chaptersArrived(token, loaded.value.chapters(series.mangaId))
                } else {
                    val painted = kind == LoadKind.First && paintKept(loaded.value, token)
                    loadBoth(loaded.value, token, painted)
                }
            }
        }
    }

    /**
     * Details and chapters at once. The page is ready when the details are, so a slow chapter list never hides the title. A title
     * this device kept an answer for paints at once from it on a first load, and the source is asked behind it: what it says
     * replaces the kept copy, and a source that cannot be reached leaves the kept copy up without a word.
     */
    private suspend fun loadBoth(
        source: SourceClient,
        token: Int,
        painted: Boolean = false,
    ) {
        coroutineScope {
            val details = async { source.details(series.mangaId) }
            val chapters = async { source.chapters(series.mangaId) }
            when (val outcome = details.await()) {
                is Outcome.Failure -> {
                    chapters.cancel()
                    if (!painted) detailsFailed(token, outcome.error)
                }

                is Outcome.Success -> {
                    if (token != generation) return@coroutineScope
                    page.detailsLoaded(outcome.value)
                    publish()
                    val answer = chapters.await()
                    if (painted && answer is Outcome.Failure) return@coroutineScope
                    chaptersArrived(token, answer)
                }
            }
        }
    }

    /**
     * Paints the kept chapter list with the kept details, if this device has them. The update check keeps the chapters of every saved
     * title and never its details, so a title it kept has often the one and not the other: the header then comes from the library or the
     * downloads, and the title still opens with no connection. True when it painted.
     */
    private suspend fun paintKept(
        source: SourceClient,
        token: Int,
    ): Boolean {
        val chapters = source.cachedChapters(series.mangaId) ?: return false
        val details = source.cachedDetails(series.mangaId) ?: heldHeader() ?: return false
        if (token != generation) return false
        page.detailsLoaded(details)
        publish()
        chaptersArrived(token, Outcome.Success(chapters))
        return true
    }

    /**
     * With no header kept the page failed, unless the device holds chapters of the title, or the library saves it: then the page opens
     * from those. Over a shown page the failure is one message and the page stays.
     */
    private suspend fun detailsFailed(
        token: Int,
        error: AppError,
    ) {
        if (token != generation) return
        if (page.hasDetails) {
            page.refreshing = false
            page.message = UserMessage(id = ids.next(), text = error.message, isError = true)
        } else if (!showSaved(token, withDetails = true)) {
            // A title the library saves is never a failed page: it opens under its library header, and the chapter list alone says that
            // the source could not be asked, with a retry of its own.
            val header = heldHeader()
            if (token != generation) return
            if (header != null) {
                page.detailsLoaded(header)
                page.chaptersFailed(error.toScreenError())
                page.refreshing = false
            } else {
                page.failed(error.toScreenError())
            }
        }
        publish()
    }

    private suspend fun chaptersFailed(
        token: Int,
        error: AppError,
    ) {
        if (token != generation) return
        if (!page.hasChapters && showSaved(token, withDetails = false)) {
            publish()
            return
        }
        if (token != generation) return
        page.chaptersFailed(error.toScreenError())
        publish()
    }

    private suspend fun chaptersArrived(
        token: Int,
        outcome: Outcome<List<SourceChapter>>,
    ) {
        if (token != generation) return
        when (outcome) {
            is Outcome.Success -> {
                page.chaptersLoaded(outcome.value)
                onListed()
                startDates()
            }

            is Outcome.Failure -> {
                if (!page.hasChapters && showSaved(token, withDetails = false)) {
                    publish()
                    return
                }
                if (token != generation) return
                page.chaptersFailed(outcome.error.toScreenError())
            }
        }
        page.refreshing = false
        publish()
    }

    /**
     * The source could not answer, and the title has chapters saved on this device: the page shows those and says why it shows only
     * them. The list is not told to the library, which would take it for the whole list: it would clear the new chapter marks and drop
     * the read marks of every chapter that is not saved. True when there was something to show, and false for a stale call.
     */
    private suspend fun showSaved(
        token: Int,
        withDetails: Boolean,
    ): Boolean {
        val copy = offline() ?: return false
        if (token != generation) return true
        if (withDetails) page.detailsLoaded(copy.manga)
        page.chaptersLoaded(copy.chapters)
        page.refreshing = false
        val name = page.source?.name ?: "The source"
        page.message =
            UserMessage(id = ids.next(), text = "$name can't be reached. These are the chapters saved on this device.", isError = false)
        // The release dates are the source's to give, and it is not answering.
        client = null
        return true
    }

    /** A failure ends the rounds without a word: the list works without dates. */
    private suspend fun fillDates(
        source: SourceClient,
        token: Int,
    ) {
        repeat(MAX_DATE_ROUNDS) {
            val batch = (source.chapterDates(series.mangaId) as? Outcome.Success)?.value ?: return
            if (token != generation) return
            if (page.mergeDates(batch.times)) publish()
            if (batch.done) return
        }
    }
}
