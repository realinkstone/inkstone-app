package moe.boundless.feature.downloads.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRef
import moe.boundless.core.images.ImageRequestResolver
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.downloads.AutoDownloadScope
import moe.boundless.core.model.downloads.AutoRetryPlan
import moe.boundless.core.model.downloads.DownloadFailure
import moe.boundless.core.model.downloads.DownloadFailureKind
import moe.boundless.core.model.downloads.DownloadGate
import moe.boundless.core.model.downloads.DownloadKey
import moe.boundless.core.model.downloads.DownloadPaths
import moe.boundless.core.model.downloads.DownloadPolicy
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadSettings
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadTrigger
import moe.boundless.core.model.downloads.DownloadWait
import moe.boundless.core.model.downloads.MeteredPolicy
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.core.preferences.DownloadPreferences
import moe.boundless.data.downloads.DownloadFiles
import moe.boundless.data.downloads.DownloadNetwork
import moe.boundless.data.downloads.DownloadQueue
import moe.boundless.data.downloads.DownloadRequest
import moe.boundless.data.downloads.DownloadStore
import moe.boundless.data.downloads.NoRetryScheduler
import moe.boundless.data.downloads.OrphanSweep
import moe.boundless.data.downloads.PageFetch
import moe.boundless.data.downloads.PageFetcher
import moe.boundless.data.downloads.RetryScheduler
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The chapter download engine (the Flutter `DownloadEngine`): fetches a chapter's pages through the same source runtime the reader
 * uses, writes them below the downloads folder (a `.part` file renamed once whole, so a retry only fetches what is missing) and
 * keeps the [DownloadStore] in step. One chapter per title downloads at a time and Concurrent Series sets how many titles run
 * together; within a chapter Download Threads pages run at once. A page that fails on the network is retried per the Retry
 * settings, requests to one source are spaced by Request Delay, and a site whose security check needs a person is set aside
 * instead of failing its chapters. A chapter that still fails on the network is tried again by itself later (after 1 minute, then
 * longer) while the device is online: it stays failed while it waits, then goes back through the same gates as any queued chapter.
 *
 * Everything runs on [scope], which must be single threaded: the engine keeps its state in plain fields and relies on that.
 */
public class DownloadEngine internal constructor(
    private val store: DownloadStore,
    private val files: DownloadFiles,
    private val preferences: DownloadPreferences,
    private val runtime: SourceRuntime,
    private val installed: InstalledSourceRepository,
    private val resolver: ImageRequestResolver,
    private val fetcher: PageFetcher,
    private val descrambler: ImageDescrambleGateway,
    private val network: DownloadNetwork,
    private val errorLog: ErrorLog,
    private val clock: Clock,
    private val dispatchers: DispatcherProvider,
    private val scope: CoroutineScope,
    private val retryScheduler: RetryScheduler = NoRetryScheduler,
) : DownloadQueue {
    private val mutableState = MutableStateFlow(DownloadEngineState())

    /** The pause and hold banners, the waits and the chapters moving. */
    public val state: StateFlow<DownloadEngineState> = mutableState.asStateFlow()

    private val mutableHeldEvents = MutableSharedFlow<DownloadGate>(extraBufferCapacity = HELD_EVENT_BUFFER)

    /** Fires when a chapter the reader just asked for is held back by the network. */
    public val heldEvents: SharedFlow<DownloadGate> = mutableHeldEvents.asSharedFlow()

    private val pacer = DownloadPacer(now = { clock.now().toEpochMilliseconds() }, sleep = { interruptibleDelay(it) })
    private val wakeups = Channel<Unit>(Channel.CONFLATED)

    // Chapter keys transferring now, and the chapter each title is on.
    private val activeKeys = LinkedHashSet<String>()
    private val activeBySeries = HashMap<String, String>()
    private val cancelRequested = HashSet<String>()

    // Titles sitting out the Delay Between Chapters wait, each holding a slot.
    private val coolingSeries = HashSet<String>()

    // Sources whose security check needs a person, held until this time.
    private val challengeHeldUntil = HashMap<String, Long>()
    private val challengeWakeups = HashSet<String>()
    private var interrupt = CompletableDeferred<Unit>()
    private var transportFailures = 0
    private var cellularThisSession = false
    private var lastHeldEventAt = 0L
    private var lastHeldEventGate: DownloadGate? = null
    private var networkWatch: Job? = null
    private var loop: Job? = null

    // The failed chapters that wait for an automatic retry, the timer of this process for the next one and what the platform was asked.
    private var retryWaiting: List<DownloadRecord> = emptyList()
    private var retryTimer: Job? = null
    private var retryTimerAt: Long? = null
    private var platformWake: PlatformWake? = null
    private var platformAsked = false

    /** Starts the loop that starts queued chapters whenever something changes. Call once, from the composition root. */
    public fun start() {
        if (loop != null) return
        loop =
            scope.launch {
                for (signal in wakeups) startEligible()
            }
    }

    /**
     * Re-runs the queue after a setting that gates it changed, after the app starts or comes to the front and when the link changes.
     * It also puts back the failed chapters whose automatic retry is due, so it is the sweep of the retries too.
     */
    public fun wake() {
        wakeups.trySend(Unit)
    }

    /**
     * Wakes the queue and returns once nothing has been transferring for a while, or after [limit]. A background job calls it to keep
     * the process alive while the chapters that came due download.
     */
    @OptIn(FlowPreview::class)
    public suspend fun runUntilIdle(limit: Duration) {
        // The job that called this has fired, so the platform holds no wake until the next sweep asks again.
        scope.launch { platformAsked = false }.join()
        wake()
        val chapterDelay = preferences.settings.first().chapterDelaySeconds
        val settle = RUN_SETTLE + chapterDelay.seconds
        withTimeoutOrNull(limit) {
            mutableState
                .map { it.active.isEmpty() }
                .distinctUntilChanged()
                .debounce(settle)
                .first { it }
        }
    }

    /** Called once at launch: chapters a killed process left downloading queue again, and the queue picks up. */
    public suspend fun resumeAfterLaunch() {
        store.repairAfterLaunch()
        wake()
    }

    // Entry points

    override suspend fun download(requests: List<DownloadRequest>) {
        queue(requests, DownloadTrigger.Manual, fromLibraryUpdate = false)
    }

    override suspend fun autoDownload(
        requests: List<DownloadRequest>,
        fromLibraryUpdate: Boolean,
    ) {
        queue(requests, DownloadTrigger.Automatic, fromLibraryUpdate)
    }

    private suspend fun queue(
        requests: List<DownloadRequest>,
        trigger: DownloadTrigger,
        fromLibraryUpdate: Boolean,
    ) {
        var queued = false
        val settings = preferences.settings.first()
        for (request in requests) {
            val series = request.chapter.series
            if (fromLibraryUpdate && !autoDownloadScopeAllows(settings, series)) continue
            val record =
                DownloadRecord(
                    chapter = request.chapter,
                    mangaTitle = request.mangaTitle,
                    chapterLabel = request.chapterLabel,
                    coverUrl = request.coverUrl,
                    trigger = trigger,
                    queuedAtEpochMillis = clock.now().toEpochMilliseconds(),
                )
            if (store.enqueue(record)) queued = true
        }
        if (queued) wake()
    }

    private suspend fun autoDownloadScopeAllows(
        settings: DownloadSettings,
        series: SeriesRef,
    ): Boolean = settings.autoDownloadScope == AutoDownloadScope.AllLibrary || store.hasEverDownloaded(series)

    /** Answers an Ask for this session only; Never and Wi-Fi Only still hold. */
    public fun allowCellularThisSession() {
        cellularThisSession = true
        publish { it.copy(cellularThisSession = true) }
        wake()
    }

    // Queue control

    // The state fields are plain, so a call from another thread hops onto the engine's own one first.
    private suspend fun <T> onEngine(block: suspend () -> T): T =
        withContext(scope.coroutineContext[ContinuationInterceptor] ?: EmptyCoroutineContext) { block() }

    override suspend fun cancel(chapter: ChapterRef): Unit =
        onEngine {
            signalInterrupt()
            val key = DownloadKey.of(chapter)
            if (key in activeKeys) {
                // The transfer that is running removes the record itself once the page in hand settles.
                cancelRequested += key
                return@onEngine
            }
            store.remove(chapter)
            deleteFiles(chapter)
        }

    override suspend fun delete(chapters: List<ChapterRef>) {
        for (chapter in chapters) cancel(chapter)
    }

    /** Arms [chapter] again after a failure. */
    public suspend fun retry(chapter: ChapterRef) {
        if (store.requeue(chapter)) wake()
    }

    /** Arms every failed chapter again and returns how many there were. */
    public suspend fun retryAllFailed(): Int {
        var count = 0
        for (record in store.failed()) if (store.requeue(record.chapter)) count++
        if (count > 0) wake()
        return count
    }

    /** Pauses the queue: the chapter in flight stops after its page and keeps its files for the next start. */
    public suspend fun pauseAll(): Unit =
        onEngine {
            if (store.isPaused()) return@onEngine
            store.setPaused(true)
            signalInterrupt()
            // The transfers poll the flag and stop on their own; this only gives the screens a head start on the status.
            for (key in activeKeys.toList()) {
                store.queue().firstOrNull { it.key == key }?.let {
                    store.setStatus(
                        it.chapter,
                        DownloadStatus.Paused,
                    )
                }
            }
        }

    /** Resumes the queue. */
    public suspend fun resumeAll() {
        if (!store.isPaused()) return
        store.setPaused(false)
        publish { it.copy(pauseNotice = null) }
        transportFailures = 0
        for (record in store.queue()) if (record.status == DownloadStatus.Paused) store.setStatus(record.chapter, DownloadStatus.Queued)
        wake()
    }

    /** Sets the processing order to [orderedKeys]. */
    public suspend fun reorder(orderedKeys: List<String>) {
        store.reorder(orderedKeys)
    }

    /** Deletes every downloaded chapter from the device. */
    public suspend fun deleteAll(): Unit =
        onEngine {
            cancelRequested.addAll(activeKeys)
            signalInterrupt()
            store.clear()
            withContext(dispatchers.io) { files.deleteAll() }
        }

    /**
     * Checks that every completed chapter still has all its page files, and demotes any that lost some to failed instead of leaving a
     * stale "downloaded" claim.
     */
    public suspend fun verify(): VerifyResult {
        var verified = 0
        var missing = 0
        for (record in store.completed()) {
            val count = record.pageCount
            val intact =
                withContext(dispatchers.io) {
                    files.readText(record.chapter) != null ||
                        (count != null && count > 0 && files.pagePaths(record.chapter, count) != null)
                }
            if (intact) {
                verified++
            } else {
                missing++
                store.fail(record.chapter, "Downloaded files are missing on disk.")
            }
        }
        return VerifyResult(verified, missing)
    }

    /** Deletes the chapter folders no record refers to (a title removed, a record cleared) and reports what it freed. */
    public suspend fun cleanOrphanedFiles(): OrphanSweep {
        val keep = HashSet<String>()
        for (record in store.all()) keep += DownloadPaths.relativeFolder(record.chapter)
        return withContext(dispatchers.io) { files.sweepOrphans(keep) }
    }

    /**
     * Download All Missing: every chapter of each of [titles] that is not tracked in some state yet, one title at a time. A title
     * whose source needs a security check counts as skipped, not failed: it is waiting on a person, not broken.
     */
    public suspend fun downloadAllMissing(titles: List<DownloadTitle>): DownloadAllResult {
        var queuedChapters = 0
        var queuedTitles = 0
        var failedTitles = 0
        var skippedTitles = 0
        for (title in titles) {
            val sourceId = title.series.sourceId
            if (installed.get(sourceId) == null) {
                failedTitles++
                continue
            }
            val client = runtime.clientFor(sourceId)
            val chapters =
                when (client) {
                    is Outcome.Failure -> {
                        if (client.error is AppError.Challenge) skippedTitles++ else failedTitles++
                        continue
                    }

                    is Outcome.Success -> {
                        when (val listed = client.value.chapters(title.series.mangaId)) {
                            is Outcome.Failure -> {
                                if (listed.error is AppError.Challenge) skippedTitles++ else failedTitles++
                                continue
                            }

                            is Outcome.Success -> {
                                listed.value
                            }
                        }
                    }
                }
            val now = clock.now().toEpochMilliseconds()
            val missing =
                chapters.map {
                    DownloadRecord(
                        ChapterRef(title.series, it.id),
                        title.title,
                        it.name,
                        title.coverUrl,
                        DownloadTrigger.Manual,
                        queuedAtEpochMillis = now,
                    )
                }
            val forTitle = store.enqueueMissing(missing)
            if (forTitle > 0) {
                queuedChapters += forTitle
                queuedTitles++
            }
        }
        if (queuedChapters > 0) wake()
        return DownloadAllResult(queuedChapters, queuedTitles, failedTitles, skippedTitles)
    }

    // The queue

    private suspend fun startEligible() {
        if (store.isPaused()) {
            applyHolds(emptyMap())
            return
        }
        val settings = preferences.settings.first()
        val gated = settings.meteredPolicy != MeteredPolicy.Allow || settings.wifiOnlyForAutoDownloads
        val link = if (gated) network.refresh() else NetworkClass.Other
        if (store.isPaused()) {
            applyHolds(emptyMap())
            return
        }
        sweepRetries(settings, link.takeIf { gated })
        val holds = LinkedHashMap<String, DownloadGate>()
        val manual = HashSet<String>()
        for (record in store.queue()) {
            val key = record.key
            if (record.status != DownloadStatus.Queued || key in activeKeys) continue
            if (isChallengeHeld(record.chapter.series.sourceId)) continue
            val gate =
                DownloadPolicy.gate(
                    settings.meteredPolicy,
                    record.trigger,
                    link,
                    settings.wifiOnlyForAutoDownloads,
                    cellularThisSession,
                )
            if (gate != DownloadGate.Allow) {
                holds[key] = gate
                if (record.trigger == DownloadTrigger.Manual) manual += key
                continue
            }
            val series = seriesKey(record.chapter.series)
            if (series in activeBySeries || series in coolingSeries) continue
            if (activeBySeries.size + coolingSeries.size >= settings.maxActiveSeries) continue
            activeKeys += key
            activeBySeries[series] = key
            publish { it.copy(active = activeKeys.toSet()) }
            scope.launch { runTransfer(record) }
        }
        applyHolds(holds, manual)
        askPlatformWake(settings)
    }

    private fun applyHolds(
        holds: Map<String, DownloadGate>,
        manual: Set<String> = emptySet(),
    ) {
        val previous = mutableState.value.waits
        val newlyHeld = ArrayList<DownloadGate>()
        for ((key, gate) in holds) if (key !in previous && key in manual) newlyHeld += gate
        val waits = holds.mapValues { if (it.value == DownloadGate.AskCellular) DownloadWait.CellularApproval else DownloadWait.Wifi }
        publish { it.copy(waits = waits, held = DownloadPolicy.strongestHold(holds.values)) }
        if (holds.isNotEmpty()) ensureNetworkWatch()
        if (newlyHeld.isNotEmpty()) announceHold(DownloadPolicy.strongestHold(newlyHeld))
    }

    // Runs the queue again whenever the link changes, so a chapter held for Wi-Fi or a retry waiting for a link starts when it is back.
    private fun ensureNetworkWatch() {
        if (networkWatch?.isActive == true) return
        networkWatch = scope.launch { network.changes.collect { wake() } }
    }

    private fun announceHold(gate: DownloadGate) {
        val now = clock.now().toEpochMilliseconds()
        if (lastHeldEventGate == gate && now - lastHeldEventAt < HELD_EVENT_SPACING_MS) return
        lastHeldEventAt = now
        lastHeldEventGate = gate
        mutableHeldEvents.tryEmit(gate)
    }

    // One chapter

    private suspend fun runTransfer(initial: DownloadRecord) {
        val key = initial.key
        val chapter = initial.chapter
        var failed = false
        var completed = false
        var failure: TransferError? = null
        var countsTowardPause = true
        try {
            store.setStatus(chapter, DownloadStatus.Downloading)
            val content = loadPageList(initial)
            if (cancelRequested.remove(key)) {
                finishCancel(chapter)
                return
            }
            if (store.isPaused()) {
                parkPaused(chapter)
                return
            }
            // A novel chapter is one block of text, saved whole; a comic chapter is its pages.
            content.text?.let { text ->
                val bytes = saveText(chapter, text)
                if (cancelRequested.remove(key)) {
                    finishCancel(chapter)
                    return
                }
                completed = true
                store.complete(chapter, bytes, clock.now().toEpochMilliseconds())
                return
            }
            if (content.pages.isEmpty()) throw TransferError("This chapter has no downloadable pages.", TransferError.Kind.Chapter)
            val total = content.pages.size
            // The saved files are always plain pictures: a scrambled page is put back in order before it is kept.
            store.setPages(chapter, total, scrambled = false)
            withContext(dispatchers.io) { files.prepare(chapter) }
            // Resume by existence: a page whose final file is there and not empty is skipped.
            val remaining = withContext(dispatchers.io) { files.missingPages(chapter, total) }
            var downloaded = total - remaining.size
            store.setProgress(chapter, downloaded)
            var wroteAt = clock.now().toEpochMilliseconds()

            val failedPages = ArrayList<TransferError>()
            var cursor = 0
            // A worker that a pause or a cancel stopped may leave the page it took undone.
            var stopped = false
            val settings = preferences.settings.first()
            coroutineScope {
                repeat(minOf(remaining.size, settings.pageThreads)) {
                    launch {
                        while (true) {
                            if (key in cancelRequested || store.isPaused()) {
                                stopped = true
                                return@launch
                            }
                            // The cursor is read after the last suspension point, so two workers never take the same page.
                            if (cursor >= remaining.size) return@launch
                            val index = remaining[cursor++]
                            try {
                                if (!downloadPageWithRetry(key, initial, content, index)) {
                                    stopped = true
                                    return@launch
                                }
                                downloaded++
                            } catch (e: TransferError) {
                                failedPages += e
                                errorLog.record(
                                    "Download page $index of \"${initial.chapterLabel}\" failed: ${e.message}",
                                    LogLevel.Warning,
                                )
                            }
                            // One write a second: each one re-runs every query that watches the queue.
                            val now = clock.now().toEpochMilliseconds()
                            if (now - wroteAt >= PROGRESS_WRITE_MS) {
                                wroteAt = now
                                store.setProgress(chapter, downloaded)
                            }
                        }
                    }
                }
            }
            // Always the true count once the workers end, so pause, failure, cancel and completion read it right.
            store.setProgress(chapter, downloaded)

            if (cancelRequested.remove(key)) {
                finishCancel(chapter)
                return
            }
            if (store.isPaused()) {
                // Partial progress stays on disk for the next start, and the key keeps its place in the queue.
                parkPaused(chapter)
                return
            }
            if (failedPages.any { it.kind == TransferError.Kind.Storage }) {
                // A full disk fails every page after this one, and a retry for a better link would only fetch them again to drop them:
                // the queue pauses with the reason, and the chapter waits there with the pages it has.
                pauseForStorage()
                parkPaused(chapter)
                return
            }
            if (stopped && failedPages.isEmpty()) {
                // Resumed before the pages in flight ended: the next run takes what a stopped worker left, the rest stays on disk.
                store.setStatus(chapter, DownloadStatus.Queued)
                return
            }
            val bytes = withContext(dispatchers.io) { files.byteSize(chapter) }
            if (failedPages.isNotEmpty()) {
                failed = true
                val cause = failedPages.firstOrNull { it.kind == TransferError.Kind.Network } ?: failedPages.last()
                failure = cause
                val count = failedPages.size
                countsTowardPause = failChapter(initial, cause, "$count page${if (count == 1) "" else "s"} failed to download", bytes)
            } else {
                completed = true
                store.complete(chapter, bytes, clock.now().toEpochMilliseconds())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") thrown: Exception,
        ) {
            // A full disk or a vanished folder fails the chapter, not the engine.
            val e = thrown as? TransferError ?: TransferError(thrown.message ?: "The download failed.", TransferError.Kind.Chapter)
            when {
                cancelRequested.remove(key) -> {
                    finishCancel(chapter)
                }

                e.isChallenge -> {
                    // A security check is waiting on a person or on its own back off. The chapter stays queued, nothing is marked
                    // failed and the queue is not paused; each try fails fast until the check is done.
                    holdForChallenge(chapter.series.sourceId)
                    store.setStatus(chapter, DownloadStatus.Queued)
                }

                else -> {
                    failed = true
                    failure = e
                    countsTowardPause = failChapter(initial, e, e.message, 0L)
                }
            }
        } finally {
            // A cancel that came after the last look is carried out here, so none outlives its transfer and silently cancels the
            // next download of the same chapter.
            // The key leaves the active set first, so a cancel arriving while the files go is carried out by cancel itself and
            // leaves no flag behind for the next transfer.
            val cancelled = cancelRequested.remove(key)
            activeKeys -= key
            if (cancelled) withContext(NonCancellable) { finishCancel(chapter) }
            val series = seriesKey(chapter.series)
            // The slot is held by the cooling set before it leaves the active one, so no wake in between starts the next chapter.
            if (completed) coolingSeries += series
            if (activeBySeries[series] == key) activeBySeries.remove(series)
            publish { it.copy(active = activeKeys.toSet()) }
            if (completed) {
                transportFailures = 0
            } else if (failed && countsTowardPause) {
                failure?.let { noteFailure(it) }
            }
            // A failed chapter does not stall the queue unless it just paused it.
            scope.launch { continueQueue(series, afterCompletion = completed) }
        }
    }

    // A resume that ran between the pause check and this write has already looked for paused rows, so the row is queued again here.
    private suspend fun parkPaused(chapter: ChapterRef) {
        store.setStatus(chapter, DownloadStatus.Paused)
        if (!store.isPaused()) store.setStatus(chapter, DownloadStatus.Queued)
    }

    private suspend fun saveText(
        chapter: ChapterRef,
        text: String,
    ): Long {
        if (text.isBlank()) throw TransferError("This chapter has no text.", TransferError.Kind.Chapter)
        store.setPages(chapter, 1, scrambled = false)
        withContext(dispatchers.io) { files.writeText(chapter, text) }
        store.setProgress(chapter, 1)
        return withContext(dispatchers.io) { files.byteSize(chapter) }
    }

    private suspend fun loadPageList(record: DownloadRecord): ChapterContent {
        val sourceId = record.chapter.series.sourceId
        if (installed.get(sourceId) == null) throw TransferError("$sourceId is no longer installed.", TransferError.Kind.Chapter)
        // Live page URLs: many sources hand out short lived signed links.
        val client =
            when (val found = runtime.clientFor(sourceId)) {
                is Outcome.Success -> found.value
                is Outcome.Failure -> throw found.error.asTransfer()
            }
        return when (val pages = client.chapterPages(record.chapter.series.mangaId, record.chapter.chapterId, bypassCache = true)) {
            is Outcome.Success -> pages.value
            is Outcome.Failure -> throw pages.error.asTransfer()
        }
    }

    private fun AppError.asTransfer(): TransferError =
        when (this) {
            is AppError.Challenge -> {
                TransferError(message, TransferError.Kind.Challenge)
            }

            is AppError.Network -> {
                TransferError(message, TransferError.Kind.Network)
            }

            is AppError.Http -> {
                TransferError(
                    message,
                    if (DownloadPolicy.isRetryable(status)) TransferError.Kind.Network else TransferError.Kind.Http,
                    status,
                )
            }

            else -> {
                TransferError(message, TransferError.Kind.Chapter)
            }
        }

    /** Returns false when a pause or cancel stopped it before another attempt. */
    private suspend fun downloadPageWithRetry(
        key: String,
        record: DownloadRecord,
        content: ChapterContent,
        index: Int,
    ): Boolean {
        val sourceId = record.chapter.series.sourceId
        var attempt = 0
        while (true) {
            val settings = preferences.settings.first()
            try {
                val sent =
                    pacer.run(sourceId, settings.requestDelayMs.milliseconds) {
                        if (key in cancelRequested || store.isPaused()) return@run false
                        downloadPage(record, content, index)
                        true
                    }
                return sent
            } catch (e: TransferError) {
                val retryable = e.kind == TransferError.Kind.Network
                if (!retryable || attempt >= settings.retryCount) throw e
                e.retryAfter?.let { pacer.holdFor(sourceId, it) }
                attempt++
                interruptibleDelay(DownloadPolicy.retryDelay(attempt, settings.retryDelayMs.milliseconds, e.retryAfter))
                if (key in cancelRequested || store.isPaused()) return false
            }
        }
    }

    private suspend fun downloadPage(
        record: DownloadRecord,
        content: ChapterContent,
        index: Int,
    ) {
        val chapter = record.chapter
        val url = content.pages[index]
        // A page may carry headers and a recipe of its own, as the reader reads it, so the file saved is the picture put back in order.
        val recipe = content.pageRecipes[url]
        val ref =
            ImageRef(
                url = url,
                sourceId = chapter.series.sourceId,
                headers = content.pageHeaders[url]?.let { own -> content.headers.orEmpty() + own } ?: content.headers,
                scrambled = content.scrambled || recipe != null,
                recipe = recipe,
            )
        // Resolved at the moment of the request, so a security check solved a second ago applies to this page.
        val request = resolver.resolve(ref)
        val part = files.partFile(chapter, index)
        when (val result = fetcher.fetch(request, part, PAGE_TIMEOUT)) {
            is PageFetch.Saved -> {
                if (result.bytes <= 0L) throw TransferError("Empty response downloading page $index", TransferError.Kind.Http)
                // A scrambled page is put back in order here, once, so every file on disk is a plain picture and the readers need
                // no response headers to draw it later.
                if (request.descramble) putBackInOrder(chapter, index, result.headers, request.recipe)
                withContext(dispatchers.io) { files.commit(chapter, index) }
            }

            is PageFetch.Status -> {
                throw TransferError(
                    "HTTP ${result.code} downloading page $index",
                    if (DownloadPolicy.isRetryable(result.code)) TransferError.Kind.Network else TransferError.Kind.Http,
                    result.code,
                    DownloadPolicy.parseRetryAfter(result.retryAfter, clock.now().toEpochMilliseconds()),
                )
            }

            is PageFetch.Failed -> {
                throw TransferError(result.message, TransferError.Kind.Network)
            }

            is PageFetch.NotSaved -> {
                throw TransferError(result.message, TransferError.Kind.Storage)
            }
        }
    }

    private suspend fun putBackInOrder(
        chapter: ChapterRef,
        index: Int,
        headers: Map<String, String>,
        recipe: String?,
    ) {
        val bytes = withContext(dispatchers.io) { files.readPart(chapter, index) }
        when (val restored = descrambler.descramble(bytes, headers, recipe)) {
            is Outcome.Success -> withContext(dispatchers.io) { files.writePart(chapter, index, restored.value) }

            is Outcome.Failure -> throw TransferError(
                "Page $index could not be put back in order: ${restored.error.message}",
                TransferError.Kind.Http,
            )
        }
    }

    private suspend fun finishCancel(chapter: ChapterRef) {
        store.remove(chapter)
        deleteFiles(chapter)
    }

    private suspend fun deleteFiles(chapter: ChapterRef) {
        withContext(dispatchers.io) { files.deleteChapter(chapter) }
    }

    private suspend fun pauseForStorage() {
        if (!store.isPaused()) {
            store.setPaused(true)
            signalInterrupt()
        }
        publish { it.copy(pauseNotice = "Downloads paused: there is no room on this device for more pages. Free some space, then resume.") }
    }

    // Only the final network failures pause the queue: one that waits for an automatic retry is not held against the connection.
    private fun noteFailure(cause: TransferError) {
        if (cause.kind != TransferError.Kind.Network) return
        transportFailures++
        if (transportFailures < DownloadPolicy.TRANSPORT_FAILURE_PAUSE_THRESHOLD) return
        transportFailures = 0
        scope.launch {
            if (store.isPaused()) return@launch
            store.setPaused(true)
            publish {
                it.copy(
                    pauseNotice =
                        "Downloads paused after ${DownloadPolicy.TRANSPORT_FAILURE_PAUSE_THRESHOLD} chapters in a row " +
                            "failed on the network. Check your connection, then resume.",
                )
            }
        }
    }

    private suspend fun continueQueue(
        series: String,
        afterCompletion: Boolean,
    ) {
        try {
            val delay = preferences.settings.first().chapterDelaySeconds
            if (afterCompletion && delay > 0 && !store.isPaused() && store.queue().any { it.status == DownloadStatus.Queued }) {
                publish { it.copy(cooling = true) }
                interruptibleDelay(delay.seconds)
            }
        } finally {
            // Taken in runTransfer when the chapter completed, so the series never shows as free before its wait is settled.
            if (afterCompletion) {
                coolingSeries -= series
                publish { it.copy(cooling = coolingSeries.isNotEmpty()) }
            }
        }
        wake()
    }

    // Automatic retries

    // Writes the failure of [record]. One that waiting can fix is scheduled for an automatic retry; the others stay failed, and so
    // does this one once its attempts are spent. Returns whether the failure counts toward pausing the queue (see noteFailure).
    private suspend fun failChapter(
        record: DownloadRecord,
        cause: TransferError,
        message: String,
        bytes: Long,
    ): Boolean {
        val chapter = record.chapter
        if (cause.kind != TransferError.Kind.Network) {
            store.fail(chapter, message, bytes, DownloadFailure(DownloadFailureKind.Permanent))
            return true
        }
        val settings = preferences.settings.first()
        if (!settings.autoRetryFailed) {
            store.fail(chapter, message, bytes, DownloadFailure(DownloadFailureKind.Network))
            return true
        }
        val spent = store.record(chapter)?.attemptCount ?: 0
        val offline = network.refresh() == NetworkClass.None
        val plan = DownloadPolicy.autoRetryPlan(spent, settings.autoRetryAttempts, clock.now().toEpochMilliseconds(), offline)
        return when (plan) {
            is AutoRetryPlan.Wait -> {
                store.fail(chapter, message, bytes, DownloadFailure(DownloadFailureKind.Network, plan.attempt, plan.atEpochMillis))
                false
            }

            is AutoRetryPlan.GiveUp -> {
                store.fail(chapter, message, bytes, DownloadFailure(DownloadFailureKind.Network, plan.attempts))
                errorLog.record("Download of \"${record.chapterLabel}\" gave up after ${plan.attempts} retries: $message", LogLevel.Warning)
                true
            }
        }
    }

    // Looks at the failed chapters waiting for an automatic retry. Those that came due go back in the queue, where the gates hold
    // them like any queued chapter, and the timer is set for the others. [knownLink] is the link when the caller has just read it.
    private suspend fun sweepRetries(
        settings: DownloadSettings,
        knownLink: NetworkClass?,
    ) {
        val waiting = store.failed().filter { it.nextRetryAtEpochMillis != null }
        if (!settings.autoRetryFailed) {
            // Turned off: what waited reads as a plain failure now, and a tap on Retry tries it again.
            for (record in waiting) store.forgetRetry(record.chapter)
            armRetryTimer(emptyList())
            return
        }
        if (waiting.isEmpty()) {
            armRetryTimer(emptyList())
            return
        }
        ensureNetworkWatch()
        val now = clock.now().toEpochMilliseconds()
        val (due, ahead) = waiting.partition { it.retryAt <= now }
        // Without a link nothing is tried and no attempt is spent: the chapters wait, and the link coming back runs the queue again.
        val parked = due.isNotEmpty() && (knownLink ?: network.refresh()) == NetworkClass.None
        if (!parked) for (record in due) store.requeueForRetry(record.chapter)
        armRetryTimer(if (parked) waiting else ahead)
    }

    // Only a record that waits for a retry is asked, and it has a time.
    private val DownloadRecord.retryAt: Long get() = nextRetryAtEpochMillis ?: 0L

    // Keeps [waiting] and sets the timer of this process for the next one that is not due yet. One that is due and waits for a link
    // has no timer: the link coming back wakes the queue.
    private fun armRetryTimer(waiting: List<DownloadRecord>) {
        retryWaiting = waiting
        val now = clock.now().toEpochMilliseconds()
        val next = waiting.map { it.retryAt }.filter { it > now }.minOrNull()
        if (next == null) {
            retryTimer?.cancel()
            retryTimer = null
            retryTimerAt = null
        } else if (retryTimerAt != next || retryTimer?.isActive != true) {
            retryTimer?.cancel()
            retryTimerAt = next
            retryTimer =
                scope.launch {
                    delay((next - now).milliseconds)
                    wake()
                }
        }
    }

    // Asks the platform to wake the app for the earliest waiting retry, or takes the wake back when none waits. It waits for the queue to
    // be idle: a background run the platform started would be replaced under the downloads it holds the process for.
    private fun askPlatformWake(settings: DownloadSettings) {
        if (activeKeys.isNotEmpty() || coolingSeries.isNotEmpty()) return
        val asked =
            retryWaiting
                .minOfOrNull { it.retryAt }
                ?.let { at -> PlatformWake(at, unmeteredOnly = retryWaiting.none { runsOnCellular(it, settings) }) }
        if (platformAsked && asked == platformWake) return
        platformAsked = true
        platformWake = asked
        if (asked == null) retryScheduler.cancel() else retryScheduler.schedule(asked.atEpochMillis, asked.unmeteredOnly)
    }

    // Whether the gates would let [record] download over a mobile connection.
    private fun runsOnCellular(
        record: DownloadRecord,
        settings: DownloadSettings,
    ): Boolean =
        DownloadPolicy.gate(
            settings.meteredPolicy,
            record.trigger,
            NetworkClass.Cellular,
            settings.wifiOnlyForAutoDownloads,
            cellularThisSession,
        ) == DownloadGate.Allow

    // What the platform was last asked for: a wake at a time, on any link or only an unmetered one.
    private data class PlatformWake(
        val atEpochMillis: Long,
        val unmeteredOnly: Boolean,
    )

    // Challenge holds

    private fun isChallengeHeld(sourceId: String): Boolean {
        val until = challengeHeldUntil[sourceId] ?: return false
        if (clock.now().toEpochMilliseconds() < until) return true
        challengeHeldUntil.remove(sourceId)
        return false
    }

    // Sets the source aside and re-runs the queue when that lapses, so held chapters resume by themselves once the check is done.
    private fun holdForChallenge(sourceId: String) {
        challengeHeldUntil[sourceId] = clock.now().toEpochMilliseconds() + DownloadPolicy.CHALLENGE_HOLD.inWholeMilliseconds
        if (!challengeWakeups.add(sourceId)) return
        scope.launch {
            delay(DownloadPolicy.CHALLENGE_HOLD)
            challengeWakeups.remove(sourceId)
            wake()
        }
    }

    // Interrupts

    private fun signalInterrupt() {
        val previous = interrupt
        interrupt = CompletableDeferred()
        previous.complete(Unit)
    }

    // Ends early when a pause or a cancel signals the engine.
    private suspend fun interruptibleDelay(delay: Duration) {
        if (delay <= Duration.ZERO) return
        withTimeoutOrNull(delay) { interrupt.await() }
    }

    private fun publish(change: (DownloadEngineState) -> DownloadEngineState) {
        mutableState.update(change)
    }

    private fun seriesKey(series: SeriesRef): String = "${series.sourceId}:${series.mangaId}"

    private companion object {
        val PAGE_TIMEOUT: Duration = 30.seconds
        const val HELD_EVENT_BUFFER = 4
        const val HELD_EVENT_SPACING_MS = 10_000L
        const val PROGRESS_WRITE_MS = 1_000L

        // How long nothing must move before a background run of the queue counts as finished.
        val RUN_SETTLE: Duration = 8.seconds
    }
}

/** A title Download All Missing walks: where its chapters come from and how the queue names it. */
public data class DownloadTitle(
    val series: SeriesRef,
    val title: String,
    val coverUrl: String?,
)
