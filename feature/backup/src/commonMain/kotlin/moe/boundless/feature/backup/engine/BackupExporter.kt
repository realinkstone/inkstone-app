package moe.boundless.feature.backup.engine

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.backup.BackupSections
import moe.boundless.core.model.backup.ImportedNumbers
import moe.boundless.core.model.backup.ReadMarkGroup
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.preferences.backup.PreferenceBlobs
import moe.boundless.core.preferences.backup.RetainedBlobs
import moe.boundless.data.backup.container.BackupCipher
import moe.boundless.data.backup.format.BackupDownload
import moe.boundless.data.backup.format.BackupLibraryRecord
import moe.boundless.data.backup.format.BackupWriter
import moe.boundless.data.downloads.DownloadStore
import moe.boundless.data.library.LinkedSources
import moe.boundless.data.library.backup.history.HistoryBackup
import moe.boundless.data.library.backup.history.TrackingLinks
import moe.boundless.data.library.backup.library.LibraryBackup
import moe.boundless.data.reader.backup.NovelMarksBackup
import moe.boundless.data.reader.backup.NovelMarksBlob
import moe.boundless.data.sources.backup.SourcesBackup
import okio.FileSystem
import okio.Path
import kotlin.time.Clock

/** The key of the novel marks store, whose records live in the database and not in a preference blob. */
internal const val NOVEL_MARKS_KEY: String = "novel_marks_store_v1"

/**
 * Writes the sections of a backup in the key order of the file (backup design 5): the header, the stores, the library, the
 * shelves, the history, the read marks, the sources, the tracker links and the Kotlin object. Each part is read from its port
 * a page at a time and written at once, and the file is renamed into place only when it is whole.
 */
internal class BackupExporter(
    private val library: LibraryBackup,
    private val linkedSources: LinkedSources,
    private val history: HistoryBackup,
    private val tracking: TrackingLinks,
    private val sources: SourcesBackup,
    private val novelMarks: NovelMarksBackup,
    private val blobs: PreferenceBlobs,
    private val retained: RetainedBlobs,
    private val downloads: DownloadStore,
    private val cipher: BackupCipher?,
    private val clock: Clock,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) {
    suspend fun export(
        sections: Set<BackupSectionId>,
        password: String?,
        target: Path,
        onProgress: (done: Int, total: Int) -> Unit,
    ): Outcome<ExportedBackup> {
        val written = sections.filterTo(LinkedHashSet()) { it !in BackupSections.unavailable } + BackupSectionId.OtherSettings
        if (written.size == 1) return Outcome.Failure(AppError.InvalidInput(BackupMessages.NOTHING_SELECTED))
        val writer =
            when (val created = BackupWriter.create(target, cipher, password)) {
                is Outcome.Failure -> return created
                is Outcome.Success -> created.value
            }
        var finished = false
        try {
            val plan = Plan(written, onProgress)
            val result = write(writer, plan)
            if (result is Outcome.Failure) return result
            val sealed = writer.finish()
            if (sealed is Outcome.Failure) return sealed
            finished = true
            val size = fileSystem.metadataOrNull(target)?.size ?: 0L
            return Outcome.Success(ExportedBackup(target, written, size, plan.titles, plan.historyRows))
        } finally {
            if (!finished) writer.abort()
        }
    }

    private suspend fun write(
        writer: BackupWriter,
        plan: Plan,
    ): Outcome<Unit> {
        val sections = plan.sections
        plan.step()
        writer.header(clock.now().toEpochMilliseconds()).orReturn { return it }
        val stores = collectStores(sections)
        writer.stores(stores).orReturn { return it }
        plan.step()
        if (BackupSectionId.LibraryAndCategories in sections) {
            val titles = ArrayList<BackupLibraryRecord>()
            when (val read = collectLibrary(titles)) {
                is Outcome.Failure -> return read
                is Outcome.Success -> Unit
            }
            plan.titles = titles.size
            writer.library(titles.asSequence()).orReturn { return it }
            val categories =
                when (val read = library.categories()) {
                    is Outcome.Failure -> return read
                    is Outcome.Success -> read.value
                }
            writer.categories(categories.asSequence()).orReturn { return it }
        }
        plan.step()
        var banked = 0L
        if (BackupSectionId.History in sections) {
            val rows = ArrayList<HistoryRecord>()
            collectPages(history.exportHistory(), rows).orReturn { return it }
            plan.historyRows = rows.size
            writer.history(rows.asSequence()).orReturn { return it }
        }
        if (BackupSectionId.Downloads in sections) {
            val completed =
                downloads.completed().map {
                    BackupDownload(
                        it.chapter.series.sourceId,
                        it.chapter.series.mangaId,
                        it.chapter.chapterId,
                        it.completedAtEpochMillis ?: 0L,
                    )
                }
            writer.downloads(completed.asSequence()).orReturn { return it }
        }
        if (BackupSectionId.History in sections) {
            val marks = ArrayList<ReadMarkGroup>()
            collectPages(history.exportReadMarks(), marks).orReturn { return it }
            writer.readChapters(marks.asSequence()).orReturn { return it }
            val numbers = ArrayList<ImportedNumbers>()
            collectPages(history.exportImportedNumbers(), numbers).orReturn { return it }
            writer.readNumbers(numbers.asSequence()).orReturn { return it }
            banked = (history.bankedMs() as? Outcome.Success)?.value ?: 0L
        }
        plan.step()
        if (BackupSectionId.ExtensionsAndRepos in sections) {
            val snapshot =
                when (val read = sources.snapshot()) {
                    is Outcome.Failure -> return read
                    is Outcome.Success -> read.value
                }
            writer.extensionIds(snapshot.installedIds.asSequence()).orReturn { return it }
            writer.repos(snapshot.repos.asSequence()).orReturn { return it }
        }
        plan.step()
        if (BackupSectionId.TrackingLinks in sections) {
            val links = ArrayList<TrackingLink>()
            collectPages(tracking.export(), links).orReturn { return it }
            writer.trackingLinks(links.asSequence()).orReturn { return it }
        }
        currentCoroutineContext().ensureActive()
        return writer.boundlessKmp(banked)
    }

    // The preference blobs of the sections written, each from its adapter or, for a store this build has none for, from the
    // retained blobs. Novel marks come from the database.
    private suspend fun collectStores(sections: Set<BackupSectionId>): Map<String, JsonObject> {
        val result = LinkedHashMap<String, JsonObject>()
        val kept = retained.all()
        for (key in BackupSections.storeKeysOf(sections)) {
            currentCoroutineContext().ensureActive()
            val blob =
                when (key) {
                    NOVEL_MARKS_KEY -> novelMarkBlob()
                    else -> blobs.blobFor(key)?.read() ?: kept[key]
                }
            if (blob != null) result[key] = blob
        }
        if (BackupSectionId.OtherSettings in sections) {
            for ((key, blob) in kept) {
                if (key !in result && BackupSections.ofStoreKey(key) == BackupSectionId.OtherSettings &&
                    !BackupSections.isDeviceLocal(key)
                ) {
                    result[key] = blob
                }
            }
        }
        return result
    }

    private suspend fun novelMarkBlob(): JsonObject? =
        when (val read = novelMarks.export()) {
            is Outcome.Failure -> null
            is Outcome.Success -> read.value.let { marks -> NovelMarksBlob.toBlob(marks).takeIf { it.isNotEmpty() } }
        }

    private suspend fun collectLibrary(into: MutableList<BackupLibraryRecord>): Outcome<Unit> {
        var failure: AppError? = null
        val links =
            when (val read = linkedSources.all()) {
                is Outcome.Failure -> return read
                is Outcome.Success -> read.value
            }
        library.export().collect { page ->
            currentCoroutineContext().ensureActive()
            when (page) {
                is Outcome.Failure -> {
                    failure = page.error
                }

                is Outcome.Success -> {
                    page.value.entries.mapTo(into) { entry ->
                        BackupLibraryRecord(entry, LinkedSourcesCodec.encode(links[entry.series].orEmpty()))
                    }
                }
            }
        }
        return failure?.let { Outcome.Failure(it) } ?: Outcome.Success(Unit)
    }

    private suspend fun <T> collectPages(
        pages: Flow<Outcome<List<T>>>,
        into: MutableList<T>,
    ): Outcome<Unit> {
        var failure: AppError? = null
        pages.collect { page ->
            currentCoroutineContext().ensureActive()
            when (page) {
                is Outcome.Failure -> failure = page.error
                is Outcome.Success -> into += page.value
            }
        }
        return failure?.let { Outcome.Failure(it) } ?: Outcome.Success(Unit)
    }

    private class Plan(
        val sections: Set<BackupSectionId>,
        private val onProgress: (done: Int, total: Int) -> Unit,
    ) {
        var titles: Int = 0
        var historyRows: Int = 0
        private var done = 0

        fun step() {
            onProgress(done++, STEPS)
        }

        private companion object {
            const val STEPS = 5
        }
    }

    private inline fun Outcome<Unit>.orReturn(early: (Outcome.Failure) -> Nothing) {
        if (this is Outcome.Failure) early(this)
    }
}
