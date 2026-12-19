package moe.boundless.data.local.folders

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.boundless.core.common.Breadcrumbs
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.data.local.ChapterImporter
import moe.boundless.data.local.ChapterSource
import moe.boundless.data.local.ImportedChapter
import moe.boundless.data.local.ImportedChapterResult
import moe.boundless.data.local.ImportedSeries
import moe.boundless.data.local.LocalCovers
import moe.boundless.data.local.LocalFiles
import moe.boundless.data.local.LocalImportException
import moe.boundless.data.local.LocalLibrary
import moe.boundless.data.local.LocalMedium
import okio.FileSystem
import okio.IOException
import okio.Path
import kotlin.math.floor
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Where a folder's scan is. */
public enum class ScanPhase {
    Opening,
    Listing,
    Importing,
    Finishing,
}

public data class ScanProgress(
    val phase: ScanPhase,
    val done: Int = 0,
    val total: Int = 0,
    /** The chapter being imported. */
    val name: String? = null,
)

/**
 * Brings the watched folders and the imported titles in step: copies new and changed files into app storage, flags files that
 * disappeared, and never deletes anything the reader can see in their folder. One folder is scanned at a time, and asking again
 * for a folder that is being scanned joins that scan.
 */
public interface FolderScanner {
    /** Whether this device can watch folders. When it cannot, the screens leave the section out. */
    public val supported: Boolean

    /** The folders being scanned and how far each is. A folder that is idle is not in the map. */
    public val progress: StateFlow<Map<String, ScanProgress>>

    /** Scans one folder and returns when it is done. [manual] retries files that failed before at the same size and date. */
    public suspend fun scan(
        folderId: String,
        manual: Boolean = false,
    )

    /** Scans every folder that scans automatically, or every folder when [manual]. */
    public suspend fun scanAll(manual: Boolean = false)

    /** Stops the scan of [folderId] after the file it is on. */
    public fun cancel(folderId: String)

    /** Registers the picked folder and starts scanning it in the background. */
    public suspend fun addFolder(grant: FolderGrant): AddedFolder

    /** Points a folder at a freshly picked grant and scans it again. */
    public suspend fun relink(
        folderId: String,
        grant: FolderGrant,
    )

    /**
     * Stops watching a folder. The reader's own files are never touched. Its imported titles are deleted with it when
     * [deleteCopies], else they stay and are no longer tied to it.
     */
    public suspend fun removeFolder(
        folderId: String,
        deleteCopies: Boolean,
    )

    /** Deletes the chapters whose file is gone from the folder, and their copies. Returns how many. */
    public suspend fun removeMissingChapters(folderId: String): Int

    /** Starts the scan a few seconds after launch. Calling it again does nothing. */
    public fun start()

    /** The app came back to the front: folders not scanned for a while are scanned again. */
    public fun resumed()
}

/** The scanner of a device with no folder backend: nothing is watched and nothing is scanned. */
internal class UnsupportedFolderScanner(
    private val folders: WatchedFolders,
) : FolderScanner {
    override val supported: Boolean = false
    override val progress: StateFlow<Map<String, ScanProgress>> = MutableStateFlow(emptyMap<String, ScanProgress>()).asStateFlow()

    override suspend fun scan(
        folderId: String,
        manual: Boolean,
    ) = Unit

    override suspend fun scanAll(manual: Boolean) = Unit

    override fun cancel(folderId: String) = Unit

    override suspend fun addFolder(grant: FolderGrant): AddedFolder = folders.add(grant)

    override suspend fun relink(
        folderId: String,
        grant: FolderGrant,
    ) = Unit

    override suspend fun removeFolder(
        folderId: String,
        deleteCopies: Boolean,
    ) {
        folders.remove(folderId)
    }

    override suspend fun removeMissingChapters(folderId: String): Int = 0

    override fun start() = Unit

    override fun resumed() = Unit
}

internal class DefaultFolderScanner(
    private val folders: WatchedFolders,
    private val library: LocalLibrary,
    private val importer: ChapterImporter,
    private val files: LocalFiles,
    private val covers: LocalCovers,
    private val backend: FolderBackend,
    private val fileSystem: FileSystem,
    private val clock: Clock,
    private val dispatchers: DispatcherProvider,
    private val errorLog: ErrorLog,
    private val launchDelay: Duration = LAUNCH_DELAY,
    private val resumeInterval: Duration = RESUME_INTERVAL,
    guardDir: Path? = null,
) : FolderScanner {
    private val guard = guardDir?.let { FolderScanGuard(it, errorLog, fileSystem) }
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.io)
    private val one = Mutex()
    private val state = Mutex()
    private val pending = mutableMapOf<String, Deferred<Unit>>()
    private val progressNow = MutableStateFlow<Map<String, ScanProgress>>(emptyMap())
    private val cancelled = MutableStateFlow<Set<String>>(emptySet())
    private var started = false

    override val supported: Boolean = true

    override val progress: StateFlow<Map<String, ScanProgress>> = progressNow.asStateFlow()

    override fun start() {
        if (started) return
        started = true
        scope.launch {
            delay(launchDelay)
            scanAll()
        }
    }

    override fun resumed() {
        scope.launch {
            val cutoff = clock.now().toEpochMilliseconds() - resumeInterval.inWholeMilliseconds
            for (folder in folders.all()) {
                if (folder.autoScan && (folder.lastScanAtEpochMillis ?: 0L) < cutoff) scan(folder.id)
            }
        }
    }

    override suspend fun scan(
        folderId: String,
        manual: Boolean,
    ) {
        Breadcrumbs.note("Folder scan: $folderId${if (manual) " (asked for)" else ""}")
        if (guard != null) {
            if (manual) {
                guard.forgiveFolder(folderId)
            } else if (guard.isFolderPaused(folderId)) {
                fail(folderId, FolderState.Unreadable, "Scanning this folder ended the app, so it is paused. Scan it by hand to try again.")
                return
            }
        }
        val job =
            state.withLock {
                pending[folderId] ?: scope
                    .async(start = CoroutineStart.LAZY) {
                        try {
                            one.withLock { run(folderId, manual) }
                        } finally {
                            state.withLock { pending.remove(folderId) }
                            progressNow.update { it - folderId }
                        }
                    }.also { pending[folderId] = it }
            }
        job.start()
        job.await()
    }

    override suspend fun scanAll(manual: Boolean) {
        for (folder in folders.all()) if (manual || folder.autoScan) scan(folder.id, manual)
    }

    override fun cancel(folderId: String) {
        cancelled.update { it + folderId }
    }

    override suspend fun addFolder(grant: FolderGrant): AddedFolder {
        val result = folders.add(grant)
        scope.launch { scan(result.folder.id, manual = true) }
        return result
    }

    override suspend fun relink(
        folderId: String,
        grant: FolderGrant,
    ) {
        val old = folders.byId(folderId) ?: return
        folders.relink(folderId, grant)
        if (old.kind == FolderKind.Tree && old.uri != grant.uri) runCatching { backend.forget(old) }
        scope.launch { scan(folderId, manual = true) }
    }

    override suspend fun removeFolder(
        folderId: String,
        deleteCopies: Boolean,
    ) {
        cancel(folderId)
        state.withLock { pending[folderId] }?.await()
        val folder = folders.byId(folderId) ?: return
        if (deleteCopies) {
            for (series in library.seriesForFolder(folderId)) {
                files.deleteSeries(series.id)
                library.removeSeries(series.id)
            }
        } else {
            library.detachFolder(folderId)
        }
        runCatching { backend.forget(folder) }
        folders.remove(folderId)
    }

    override suspend fun removeMissingChapters(folderId: String): Int {
        var removed = 0
        for (chapter in library.chaptersForFolder(folderId)) {
            if (!chapter.sourceMissing) continue
            library.removeChapter(chapter.seriesId, chapter.id)
            files.deleteChapter(chapter.seriesId, chapter.id)
            removed++
        }
        return removed
    }

    // ---- one scan

    private fun setProgress(
        folderId: String,
        value: ScanProgress,
    ) {
        progressNow.update { it + (folderId to value) }
    }

    private suspend fun fail(
        folderId: String,
        state: FolderState,
        message: String,
    ) {
        folders.update(folderId) {
            it.copy(
                state = state,
                lastError = message,
                lastScanAtEpochMillis = clock.now().toEpochMilliseconds(),
                lastScanStatus = FolderScanStatus.Failed,
            )
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun run(
        folderId: String,
        manual: Boolean,
    ) {
        val folder = folders.byId(folderId) ?: return
        var access: FolderAccess? = null
        try {
            setProgress(folderId, ScanProgress(ScanPhase.Opening))
            val opening = guard?.enter(folderId, "", "", "open and list ${folder.displayPath}")
            val listing =
                try {
                    val opened = backend.open(folder)
                    access = opened
                    opened.refreshed?.let { fresh ->
                        folders.update(folderId) { it.copy(uri = fresh.uri, bookmark = fresh.bookmark, displayPath = fresh.displayPath) }
                    }
                    setProgress(folderId, ScanProgress(ScanPhase.Listing))
                    opened.list(MAX_FOLDER_DEPTH, DEFAULT_MAX_FOLDER_ENTRIES)
                } finally {
                    guard?.leave(opening)
                }
            Breadcrumbs.note("Folder scan: ${listing.entries.size} entries listed")
            val planning = guard?.enter(folderId, "", "", "compare the folder with the library")
            try {
                scanListing(folderId, requireNotNull(access), listing, manual, guard)
            } finally {
                guard?.leave(planning)
            }
        } catch (failure: FolderAccessException) {
            fail(
                folderId,
                when (failure.error) {
                    FolderAccessError.Revoked -> FolderState.NeedsReauth
                    FolderAccessError.NotFound -> FolderState.Missing
                    FolderAccessError.Io -> FolderState.Unreadable
                },
                failure.message.orEmpty(),
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Exception) {
            errorLog.record("A folder scan failed: ${failure.message.orEmpty()}".trim(), LogLevel.Error)
            fail(folderId, FolderState.Unreadable, failure.message ?: "The folder could not be read.")
        } finally {
            cancelled.update { it - folderId }
            withContext(kotlinx.coroutines.NonCancellable) { runCatching { access?.close() } }
        }
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod", "CognitiveComplexMethod", "TooGenericExceptionCaught")
    private suspend fun scanListing(
        folderId: String,
        access: FolderAccess,
        listing: FolderListing,
        manual: Boolean,
        guard: FolderScanGuard?,
    ) {
        val folder = folders.byId(folderId) ?: return
        library.adoptFolderOrphans(folderId)
        sweepScratch(folderId)

        val existing =
            library.chaptersForFolder(folderId).mapNotNull { chapter ->
                chapter.sourceKey?.let {
                    ExistingChapter(
                        chapter.id,
                        chapter.seriesId,
                        it,
                        chapter.sourceFingerprint,
                        chapter.sourceMissing,
                    )
                }
            }

        // A manga EPUB an earlier version refused as a comic in a novel folder is worth another look.
        val remembered = folder.skipped.filterNot { (key, memo) -> isEpub(key) && "is a comic but its folder holds" in memo.reason }

        fun planWith(pictureBooks: Set<String>) =
            FolderPlanner.plan(
                folderId = folderId,
                entries = listing.entries,
                existing = existing,
                incompletePrefixes = listing.incompletePrefixes,
                truncated = listing.truncated,
                skipped = remembered,
                ignoredSeriesIds = folder.ignoredSeriesIds.toSet(),
                manual = manual,
                pictureBooks = pictureBooks,
            )

        // An EPUB made of pictures (manga) is a comic, which only its contents say. One imported before is known by the title it is in,
        // so only new EPUBs are opened to see.
        val comicsSeries = library.seriesForFolder(folderId).filter { it.medium == LocalMedium.Comics }.mapTo(HashSet()) { it.id }
        val known = existing.filter { it.seriesId in comicsSeries && isEpub(it.sourceKey) }.mapTo(HashSet()) { it.sourceKey }
        var plan = planWith(known)
        val toInspect = plan.toAdd.filter { !it.isImageFolder && isEpub(it.sourceKey) }
        if (toInspect.isNotEmpty()) {
            setProgress(folderId, ScanProgress(ScanPhase.Listing))
            val found = HashSet<String>()
            for (planned in toInspect) {
                if (folderId in cancelled.value) break
                if (guard?.isFileRefused(folderId, planned.sourceKey, planned.fingerprint) == true) continue
                val marker = guard?.enter(folderId, planned.sourceKey, planned.fingerprint, "look inside ${planned.sourceKey}")
                try {
                    if (isPictureBook(access, planned)) found += planned.sourceKey
                } finally {
                    guard?.leave(marker)
                }
            }
            if (found.isNotEmpty()) plan = planWith(known + found)
        }
        if (plan.listingSuspect) {
            fail(
                folderId,
                FolderState.Unreadable,
                "The folder listing came back empty, so nothing was changed. Check that the folder is still reachable.",
            )
            return
        }

        val skipped = folder.skipped.toMutableMap()
        val messages = ArrayList<String>()
        var added = 0
        var updated = 0
        var failed = 0
        val touchedSeries = LinkedHashSet<String>()
        val total = plan.toAdd.size + plan.toUpdate.size
        var done = 0

        fun recordFailure(
            planned: PlannedChapter,
            error: Throwable,
        ) {
            failed++
            val previous = skipped[planned.sourceKey]
            skipped[planned.sourceKey] =
                SkippedEntry(
                    fingerprint = planned.fingerprint,
                    reason = error.message ?: "This file could not be imported.",
                    failCount = (if (previous?.fingerprint == planned.fingerprint) previous.failCount else 0) + 1,
                )
            if (messages.size <
                MAX_REPORT_MESSAGES
            ) {
                messages += "${planned.sourceKey}: ${error.message ?: "This file could not be imported."}"
            }
        }

        fun tick(name: String) {
            done++
            setProgress(folderId, ScanProgress(ScanPhase.Importing, done, total, name))
        }

        val usedIds = HashMap<String, MutableSet<String>>()

        suspend fun idsOf(seriesId: String): MutableSet<String> =
            usedIds.getOrPut(seriesId) {
                library.chapters(seriesId).mapTo(HashSet()) { it.id }
            }

        for (series in plan.series) {
            val adds = plan.toAdd.filter { it.seriesId == series.id }
            for (planned in adds) {
                if (folderId in cancelled.value) break
                if (guard?.isFileRefused(folderId, planned.sourceKey, planned.fingerprint) == true) {
                    recordFailure(planned, LocalImportException("This file ended the app earlier, so it is skipped until it changes."))
                    tick(planned.title)
                    continue
                }
                setProgress(folderId, ScanProgress(ScanPhase.Importing, done, total, planned.title))
                val marker = guard?.enter(folderId, planned.sourceKey, planned.fingerprint, "import ${planned.sourceKey}")
                val seriesKnownBefore = library.series(series.id) != null
                val taken = idsOf(series.id)
                val chapterId = FolderPlanner.chapterIdFor(planned.sourceKey, taken)
                try {
                    files.deleteChapter(series.id, chapterId)
                    val number = floor(library.maxNumber(series.id)) + 1.0
                    val imported = importPlanned(access, planned, series.medium, series.id, chapterId, number)
                    if (library.series(series.id) == null) {
                        if (seriesKnownBefore) {
                            files.deleteChapter(series.id, chapterId)
                            break
                        }
                        library.addSeries(
                            ImportedSeries(
                                id = series.id,
                                title = series.title,
                                author = imported.author,
                                summary = imported.summary,
                                coverFile = null,
                                medium = series.medium,
                                sourceFolderId = folderId,
                                sourceDirKey = series.seriesKey,
                                createdAtEpochMillis = clock.now().toEpochMilliseconds(),
                            ),
                        )
                    }
                    library.addChapter(
                        imported.chapter.copy(
                            sourceFolderId = folderId,
                            sourceKey = planned.sourceKey,
                            sourceFingerprint = planned.fingerprint,
                        ),
                    )
                    taken += chapterId
                    skipped.remove(planned.sourceKey)
                    touchedSeries += series.id
                    added++
                } catch (cancellation: CancellationException) {
                    files.deleteChapter(series.id, chapterId)
                    throw cancellation
                } catch (failure: Exception) {
                    files.deleteChapter(series.id, chapterId)
                    recordFailure(planned, failure)
                } catch (failure: Error) {
                    files.deleteChapter(series.id, chapterId)
                    recordFailure(
                        planned,
                        LocalImportException("This file is too large to read on this device (${failure::class.simpleName})."),
                    )
                } finally {
                    guard?.leave(marker)
                }
                tick(planned.title)
            }
        }

        for (change in plan.toUpdate) {
            if (folderId in cancelled.value) break
            val planned = change.planned
            setProgress(folderId, ScanProgress(ScanPhase.Importing, done, total, planned.title))
            val series = plan.series.first { it.id == planned.seriesId }
            if (guard?.isFileRefused(folderId, planned.sourceKey, planned.fingerprint) == true) {
                recordFailure(planned, LocalImportException("This file ended the app earlier, so it is skipped until it changes."))
                tick(planned.title)
                continue
            }
            val marker = guard?.enter(folderId, planned.sourceKey, planned.fingerprint, "update ${planned.sourceKey}")
            try {
                replaceChapter(access, change.existing, planned, series.medium, folderId)
                skipped.remove(planned.sourceKey)
                touchedSeries += planned.seriesId
                updated++
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (failure: Exception) {
                recordFailure(planned, failure)
            } catch (failure: Error) {
                recordFailure(
                    planned,
                    LocalImportException("This file is too large to read on this device (${failure::class.simpleName})."),
                )
            } finally {
                guard?.leave(marker)
            }
            tick(planned.title)
        }

        setProgress(folderId, ScanProgress(ScanPhase.Finishing))

        for (restored in plan.toRestore) library.setSourceMissing(restored.seriesId, restored.id, false)
        for (move in plan.toRekey) {
            library.moveChapterSource(
                move.existing.seriesId,
                move.existing.id,
                move.planned.sourceKey,
                move.planned.fingerprint,
                move.planned.files
                    .first()
                    .name,
            )
        }
        val wasCancelled = folderId in cancelled.value
        var missing = 0
        if (!wasCancelled) {
            for (gone in plan.toMarkMissing) {
                library.setSourceMissing(gone.seriesId, gone.id, true)
                missing++
            }
        }

        val byId = plan.series.associateBy { it.id }
        for (seriesId in touchedSeries) {
            val planned = byId[seriesId] ?: continue
            if (library.series(seriesId) == null) continue
            library.setSeriesFolder(seriesId, folderId, planned.seriesKey)
            stageSidecar(access, planned)
            covers.ensure(seriesId)
        }

        val live = listing.entries.mapTo(HashSet()) { it.relPath }
        skipped.keys.retainAll(live)

        val partial = failed > 0 || listing.truncated || listing.incompletePrefixes.isNotEmpty() || wasCancelled
        val now = clock.now().toEpochMilliseconds()
        val report = FolderScanReport(added, updated, missing, plan.toRestore.size + plan.toRekey.size, failed, messages, now)
        folders.update(folderId) {
            it.copy(
                skipped = skipped,
                state = FolderState.Ok,
                lastError = null,
                lastScanAtEpochMillis = now,
                lastScanStatus = if (partial) FolderScanStatus.Partial else FolderScanStatus.Ok,
                lastReport = report,
            )
        }
    }

    private fun isEpub(sourceKey: String): Boolean = sourceKey.substringAfterLast('.', "").lowercase() == "epub"

    // A file that cannot be read here is no picture book; the import that follows reports what is wrong with it.
    private suspend fun isPictureBook(
        access: FolderAccess,
        planned: PlannedChapter,
    ): Boolean {
        val entry = planned.files.first()
        return try {
            val staged = access.stage(entry)
            try {
                importer.pictureBook(staged.path, entry.name)
            } finally {
                runCatching { staged.dispose() }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            false
        } catch (_: Error) {
            // Out of memory on a huge or hostile book: it is not a picture book, and the scan goes on.
            false
        }
    }

    private suspend fun importPlanned(
        access: FolderAccess,
        planned: PlannedChapter,
        medium: LocalMedium,
        seriesId: String,
        chapterId: String,
        number: Double,
    ): ImportedChapterResult {
        if (planned.isImageFolder) {
            val staged = ArrayList<StagedFile>()
            try {
                for (page in planned.files) staged += access.stage(page)
                return importer.importChapter(
                    ChapterSource.Pictures(planned.sourceKey.substringAfterLast('/'), staged.map { it.path }),
                    seriesId,
                    chapterId,
                    number,
                    medium,
                )
            } finally {
                for (file in staged) runCatching { file.dispose() }
            }
        }
        val entry = planned.files.first()
        val staged = access.stage(entry)
        try {
            return importer.importChapter(ChapterSource.File(entry.name, staged.path), seriesId, chapterId, number, medium)
        } finally {
            runCatching { staged.dispose() }
        }
    }

    /** Imports the changed file beside the old copy and swaps them, so a failure leaves the old copy as it was. */
    private suspend fun replaceChapter(
        access: FolderAccess,
        existing: ExistingChapter,
        planned: PlannedChapter,
        medium: LocalMedium,
        folderId: String,
    ) {
        val live = library.chapter(existing.seriesId, existing.id) ?: return
        val scratchId = "${existing.id}$SCRATCH"
        val oldId = "${existing.id}$OLD"
        val dir = files.chapterDir(existing.seriesId, existing.id)
        val scratch = files.chapterDir(existing.seriesId, scratchId)
        val old = files.chapterDir(existing.seriesId, oldId)
        files.deleteChapter(existing.seriesId, scratchId)
        try {
            val imported = importPlanned(access, planned, medium, existing.seriesId, scratchId, live.number)
            files.deleteChapter(existing.seriesId, oldId)
            if (fileSystem.exists(dir)) fileSystem.atomicMove(dir, old)
            try {
                fileSystem.atomicMove(scratch, dir)
            } catch (failure: IOException) {
                if (fileSystem.exists(old) && !fileSystem.exists(dir)) fileSystem.atomicMove(old, dir)
                throw failure
            }
            files.deleteChapter(existing.seriesId, oldId)
            val fresh = imported.chapter
            library.replaceChapter(
                live.copy(
                    title = fresh.title,
                    format = fresh.format,
                    pageCount = fresh.pageCount,
                    isProse = fresh.isProse,
                    byteSize = fresh.byteSize,
                    sourceFileName = fresh.sourceFileName,
                    sourceFolderId = folderId,
                    sourceFingerprint = planned.fingerprint,
                    sourceMissing = false,
                ),
            )
        } catch (failure: Exception) {
            files.deleteChapter(existing.seriesId, scratchId)
            throw failure
        }
    }

    /** A `cover`, `folder` or `poster` picture beside a title's chapters becomes its cover, once. */
    private suspend fun stageSidecar(
        access: FolderAccess,
        planned: PlannedSeries,
    ) {
        val sidecar = planned.sidecar ?: return
        try {
            val dir = files.seriesDir(planned.id)
            if (fileSystem.exists(dir) && fileSystem.list(dir).any { it.name.startsWith(LocalCovers.SIDECAR_PREFIX) }) return
            val staged = access.stage(sidecar)
            try {
                val extension = sidecar.name.substringAfterLast('.', "jpg").lowercase()
                fileSystem.createDirectories(dir)
                fileSystem.copy(staged.path, dir / "${LocalCovers.SIDECAR_PREFIX}$extension")
            } finally {
                runCatching { staged.dispose() }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // A cover that cannot be read is no reason to fail the scan.
        }
    }

    /** Interrupted swaps and half extracted chapters from a scan that was killed. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun sweepScratch(folderId: String) {
        for (series in library.seriesForFolder(folderId)) {
            try {
                val dir = files.seriesDir(series.id)
                if (!fileSystem.exists(dir)) continue
                for (child in fileSystem.list(dir)) {
                    val name = child.name
                    when {
                        name.endsWith(SCRATCH) -> {
                            fileSystem.deleteRecursively(child, mustExist = false)
                        }

                        name.endsWith(OLD) -> {
                            val live: Path = dir / name.removeSuffix(OLD)
                            if (fileSystem.exists(
                                    live,
                                )
                            ) {
                                fileSystem.deleteRecursively(child, mustExist = false)
                            } else {
                                fileSystem.atomicMove(child, live)
                            }
                        }
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                // A folder that cannot be tidied is tidied next time.
            }
        }
    }

    private companion object {
        const val SCRATCH = ".scan"
        const val OLD = ".old"
        const val MAX_REPORT_MESSAGES = 20
        val LAUNCH_DELAY: Duration = 5.seconds
        val RESUME_INTERVAL: Duration = 15.minutes
    }
}
