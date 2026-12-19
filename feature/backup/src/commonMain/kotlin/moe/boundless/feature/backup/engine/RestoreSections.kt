package moe.boundless.feature.backup.engine

import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.map
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.BackupSectionId
import moe.boundless.core.model.backup.BackupSections
import moe.boundless.core.model.backup.SectionPreview
import moe.boundless.core.model.backup.SectionResult
import moe.boundless.core.model.backup.StorePolicy
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.preferences.backup.PreferenceBlobs
import moe.boundless.core.preferences.backup.RetainedBlobs
import moe.boundless.data.backup.format.BackupDownload
import moe.boundless.data.backup.format.BackupReader
import moe.boundless.data.backup.format.PayloadKeys
import moe.boundless.data.downloads.DownloadQueue
import moe.boundless.data.downloads.DownloadRequest
import moe.boundless.data.downloads.DownloadStore
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.LinkedSources
import moe.boundless.data.library.backup.history.HistoryBackup
import moe.boundless.data.library.backup.history.TrackingLinks
import moe.boundless.data.library.backup.library.LibraryBackup
import moe.boundless.data.reader.backup.NovelMarksBackup
import moe.boundless.data.reader.backup.NovelMarksBlob
import moe.boundless.data.sources.backup.SourcesBackup
import moe.boundless.data.sources.state.InstalledSourceRepository

/** What a section reads from the file and how it reports progress; the engine builds one per restore. */
internal class RestoreContext(
    val reader: BackupReader,
    val payloadSizes: Map<String, Int>,
    val exportedAtEpochMillis: Long?,
) {
    private var storesRead: Outcome<Map<String, JsonObject>>? = null

    /** The `stores` map of the file, read once. */
    fun stores(): Outcome<Map<String, JsonObject>> = storesRead ?: reader.stores().also { storesRead = it }

    fun size(vararg keys: String): Int = keys.sumOf { payloadSizes[it] ?: 0 }

    fun skipped(vararg keys: String): Int = keys.sumOf { reader.report.skipped(it) }

    fun firstProblem(vararg keys: String): String? = keys.firstNotNullOfOrNull { reader.report.firstProblem(it) }
}

/** One restorable section: what it would do, and doing it. Both read through the context's reader. */
internal interface SectionRestore {
    val id: BackupSectionId

    /** How many records or stores the section goes through, for the progress bar. */
    fun total(): Int

    suspend fun preview(): Outcome<SectionPreview>

    suspend fun apply(
        onProgress: (done: Int) -> Unit,
        isActive: () -> Boolean,
    ): SectionResult
}

private fun failed(error: AppError): SectionResult = SectionResult.Failed(error.message)

private inline fun <T> Outcome<T>.valueOrFail(early: (SectionResult) -> Nothing): T =
    when (this) {
        is Outcome.Success -> value
        is Outcome.Failure -> early(failed(error))
    }

private inline fun <T> Outcome<T>.valueOrPreviewFail(early: (Outcome.Failure) -> Nothing): T =
    when (this) {
        is Outcome.Success -> value
        is Outcome.Failure -> early(this)
    }

/** Titles and shelves, with the stores filed under the library (the chapter stars). */
internal class LibrarySection(
    private val context: RestoreContext,
    private val library: LibraryBackup,
    private val linkedSources: LinkedSources,
    private val stores: StoreApplier,
) : SectionRestore {
    override val id = BackupSectionId.LibraryAndCategories

    override fun total(): Int = context.size(PayloadKeys.LIBRARY, PayloadKeys.CATEGORIES)

    override suspend fun preview(): Outcome<SectionPreview> {
        val reader = context.reader
        val categories = reader.categories().valueOrPreviewFail { return it }
        val entries = reader.library().valueOrPreviewFail { return it }.map { it.entry }
        return library.preview(categories, entries).map {
            it.copy(
                unreadable = it.unreadable + context.skipped(PayloadKeys.LIBRARY, PayloadKeys.CATEGORIES),
                unavailable = false,
            )
        }
    }

    override suspend fun apply(
        onProgress: (done: Int) -> Unit,
        isActive: () -> Boolean,
    ): SectionResult {
        val reader = context.reader
        val categories = reader.categories().valueOrFail { return it }
        val entries = reader.library().valueOrFail { return it }.map { it.entry }
        val merge = library.merge(categories, entries, onProgress, isActive).valueOrFail { return it }
        restoreLinks(reader, isActive)
        val extra = stores.apply(context, BackupSections.of(id).storeKeys)
        return SectionResult.Done(
            added = merge.titlesAdded + merge.categoriesAdded,
            updated = merge.titlesUpdated,
            failedRecords = merge.unreadable + context.skipped(PayloadKeys.LIBRARY, PayloadKeys.CATEGORIES) + extra.failed,
            firstProblem = context.firstProblem(PayloadKeys.LIBRARY, PayloadKeys.CATEGORIES) ?: extra.firstProblem,
        )
    }

    /**
     * Binds the copies a file lists for each title, once the titles are in. A link that is there, or whose title is not saved, is
     * ignored by the repository, so reading the file twice changes nothing. A file that cannot be read again binds nothing: the
     * merge has counted its records already.
     */
    private suspend fun restoreLinks(
        reader: BackupReader,
        isActive: () -> Boolean,
    ) {
        val records = (reader.library() as? Outcome.Success)?.value ?: return
        for (record in records) {
            if (!isActive()) return
            for (link in LinkedSourcesCodec.decode(record.linkedSourcesJson)) linkedSources.add(record.entry.series, link)
        }
    }
}

/** Reading history, read marks and the imported chapter numbers. */
internal class HistorySection(
    private val context: RestoreContext,
    private val history: HistoryBackup,
) : SectionRestore {
    override val id = BackupSectionId.History

    override fun total(): Int = context.size(PayloadKeys.HISTORY, PayloadKeys.READ_CHAPTERS, PayloadKeys.READ_NUMBERS)

    override suspend fun preview(): Outcome<SectionPreview> {
        val reader = context.reader
        val rows = reader.history().valueOrPreviewFail { return it }
        val marks = reader.readMarks().valueOrPreviewFail { return it }
        val numbers = reader.importedNumbers().valueOrPreviewFail { return it }
        val banked = (reader.historyBankedMs() as? Outcome.Success)?.value ?: 0L
        return history.preview(rows, marks, numbers, banked).map {
            it.copy(unreadable = it.unreadable + skipped())
        }
    }

    override suspend fun apply(
        onProgress: (done: Int) -> Unit,
        isActive: () -> Boolean,
    ): SectionResult {
        val reader = context.reader
        val rows = reader.history().valueOrFail { return it }
        val marks = reader.readMarks().valueOrFail { return it }
        val numbers = reader.importedNumbers().valueOrFail { return it }
        val banked = (reader.historyBankedMs() as? Outcome.Success)?.value ?: 0L
        val merge = history.merge(rows, marks, numbers, banked, onProgress, isActive).valueOrFail { return it }
        val notes = ArrayList<String>()
        if (merge.readMarksAdded > 0) notes += "${merge.readMarksAdded} chapters marked as read."
        return SectionResult.Done(
            added = merge.historyAdded,
            updated = merge.historyUpdated,
            failedRecords = merge.unreadable + skipped(),
            firstProblem = context.firstProblem(PayloadKeys.HISTORY, PayloadKeys.READ_CHAPTERS, PayloadKeys.READ_NUMBERS),
            notes = notes,
        )
    }

    private fun skipped(): Int = context.skipped(PayloadKeys.HISTORY, PayloadKeys.READ_CHAPTERS, PayloadKeys.READ_NUMBERS)
}

/** The links from titles to tracker entries. */
internal class TrackingSection(
    private val context: RestoreContext,
    private val links: TrackingLinks,
) : SectionRestore {
    override val id = BackupSectionId.TrackingLinks

    override fun total(): Int = context.size(PayloadKeys.TRACKING_LINKS)

    override suspend fun preview(): Outcome<SectionPreview> {
        val seq = context.reader.trackingLinks().valueOrPreviewFail { return it }
        return links.preview(seq).map { it.copy(unreadable = it.unreadable + context.skipped(PayloadKeys.TRACKING_LINKS)) }
    }

    override suspend fun apply(
        onProgress: (done: Int) -> Unit,
        isActive: () -> Boolean,
    ): SectionResult {
        val seq = context.reader.trackingLinks().valueOrFail { return it }
        val merge = links.merge(seq, onProgress, isActive).valueOrFail { return it }
        return SectionResult.Done(
            added = merge.added,
            failedRecords = merge.unreadable + context.skipped(PayloadKeys.TRACKING_LINKS),
            firstProblem = context.firstProblem(PayloadKeys.TRACKING_LINKS),
        )
    }
}

/** The saved repositories and the installed sources: network bound, so it runs last. */
internal class SourcesSection(
    private val context: RestoreContext,
    private val sources: SourcesBackup,
) : SectionRestore {
    override val id = BackupSectionId.ExtensionsAndRepos

    override fun total(): Int = context.size(PayloadKeys.EXTENSION_IDS)

    override suspend fun preview(): Outcome<SectionPreview> {
        val repos = context.reader.repos().valueOrPreviewFail { return it }
        val ids = context.reader.extensionIds().valueOrPreviewFail { return it }
        return sources.preview(repos, ids).map {
            it.copy(unreadable = it.unreadable + context.skipped(PayloadKeys.REPOS, PayloadKeys.EXTENSION_IDS))
        }
    }

    override suspend fun apply(
        onProgress: (done: Int) -> Unit,
        isActive: () -> Boolean,
    ): SectionResult {
        val repos = context.reader.repos().valueOrFail { return it }
        val ids = context.reader.extensionIds().valueOrFail { return it }
        val savedRepos = sources.restoreRepos(repos).valueOrFail { return it }
        val counts = sources.install(ids, onProgress, isActive, repos)
        val notes = ArrayList<String>()
        if (counts.notFound > 0) notes += "${counts.notFound} sources are in none of your saved repositories."
        if (counts.refused > 0) notes += "${counts.refused} sources need restricted content to be unlocked."
        return SectionResult.Done(
            added = savedRepos + counts.installed,
            failedRecords = counts.failed + context.skipped(PayloadKeys.REPOS, PayloadKeys.EXTENSION_IDS),
            firstProblem =
                if (counts.failed > 0) "${counts.failed} sources could not be installed." else context.firstProblem(PayloadKeys.REPOS),
            notes = notes,
        )
    }
}

/**
 * Completed downloads. A file holds metadata only, so restoring queues the chapters again, as the Flutter restore does: a chapter
 * already known in any state is left alone, and one whose source is not installed is skipped. The title and cover come from the
 * library when it holds the title, the label is "Chapter" and the chapter id.
 */
internal class DownloadsSection(
    private val context: RestoreContext,
    private val store: DownloadStore,
    private val queue: DownloadQueue,
    private val installed: InstalledSourceRepository,
    private val titles: LibraryRepository,
) : SectionRestore {
    override val id = BackupSectionId.Downloads

    override fun total(): Int = context.size(PayloadKeys.DOWNLOADS)

    override suspend fun preview(): Outcome<SectionPreview> {
        val downloads = context.reader.downloads().valueOrPreviewFail { return it }
        var toAdd = 0
        var known = 0
        for (download in downloads) if (store.record(chapterOf(download)) == null) toAdd++ else known++
        return Outcome.Success(SectionPreview(toAdd = toAdd, unchanged = known, unreadable = context.skipped(PayloadKeys.DOWNLOADS)))
    }

    override suspend fun apply(
        onProgress: (done: Int) -> Unit,
        isActive: () -> Boolean,
    ): SectionResult {
        val downloads = context.reader.downloads().valueOrFail { return it }
        val sourceIds = installed.installed.first().mapTo(HashSet()) { it.id }
        val seen = HashMap<SeriesRef, LibraryEntry?>()
        val batch = ArrayList<DownloadRequest>()
        var queued = 0
        var noSource = 0
        var done = 0
        for (download in downloads) {
            if (!isActive()) break
            done++
            val chapter = chapterOf(download)
            if (store.record(chapter) == null) {
                if (download.extensionId !in sourceIds) {
                    noSource++
                } else {
                    val entry = seen.getOrPut(chapter.series) { titles.get(chapter.series) }
                    batch += DownloadRequest(chapter, entry?.title ?: download.mangaId, "Chapter ${download.chapterId}", entry?.coverUrl)
                    queued++
                }
            }
            if (batch.size >= BATCH) {
                queue.download(batch.toList())
                batch.clear()
            }
            if (done % BATCH == 0) onProgress(done)
        }
        if (batch.isNotEmpty()) queue.download(batch.toList())
        onProgress(done)
        val notes = ArrayList<String>()
        if (noSource > 0) notes += "$noSource downloaded chapters were skipped because their source is not installed."
        return SectionResult.Done(
            added = queued,
            failedRecords = context.skipped(PayloadKeys.DOWNLOADS),
            firstProblem = context.firstProblem(PayloadKeys.DOWNLOADS),
            notes = notes,
        )
    }

    private fun chapterOf(download: BackupDownload) = ChapterRef(SeriesRef(download.extensionId, download.mangaId), download.chapterId)

    private companion object {
        const val BATCH = 50
    }
}

/** A section that holds settings only: each store of the file under the section replaces the store here. */
internal class SettingsSection(
    override val id: BackupSectionId,
    private val context: RestoreContext,
    private val stores: StoreApplier,
) : SectionRestore {
    private fun keys(): List<String> {
        val inFile = (context.stores() as? Outcome.Success)?.value ?: return emptyList()
        return stores.keysOf(id, inFile.keys)
    }

    override fun total(): Int = keys().size

    override suspend fun preview(): Outcome<SectionPreview> {
        context.stores().valueOrPreviewFail { return it }
        return Outcome.Success(SectionPreview(toUpdate = keys().size))
    }

    override suspend fun apply(
        onProgress: (done: Int) -> Unit,
        isActive: () -> Boolean,
    ): SectionResult {
        context.stores().valueOrFail { return it }
        val result = stores.apply(context, keys(), onProgress, isActive)
        return SectionResult.Done(updated = result.applied, failedRecords = result.failed, firstProblem = result.firstProblem)
    }
}

/** What applying a set of stores did. */
internal data class StoreResult(
    val applied: Int,
    val failed: Int,
    val firstProblem: String?,
)

/** Writes the stores of a file: to the adapter that maps them, else to the retained blobs; novel marks go to the database. */
internal class StoreApplier(
    private val blobs: PreferenceBlobs,
    private val retained: RetainedBlobs,
    private val novelMarks: NovelMarksBackup,
) {
    /** The keys of [inFile] that belong to [section], in registry order and then any key no section owns (Other Settings). */
    fun keysOf(
        section: BackupSectionId,
        inFile: Set<String>,
    ): List<String> {
        val known = BackupSections.of(section).storeKeys.filter { it in inFile }
        if (section != BackupSectionId.OtherSettings) return known
        val strays = inFile.filter { it !in BackupSections.stores.map { store -> store.key } && !BackupSections.isDeviceLocal(it) }
        return known + strays
    }

    suspend fun apply(
        context: RestoreContext,
        keys: Collection<String>,
        onProgress: (done: Int) -> Unit = {},
        isActive: () -> Boolean = { true },
    ): StoreResult {
        val inFile = (context.stores() as? Outcome.Success)?.value ?: return StoreResult(0, 0, null)
        var applied = 0
        var failed = 0
        var problem: String? = null
        var done = 0
        for (key in keys) {
            if (!isActive()) break
            val blob = inFile[key] ?: continue
            val outcome = applyOne(key, blob, context.exportedAtEpochMillis)
            if (outcome == null) {
                applied++
            } else {
                failed++
                if (problem == null) problem = outcome
            }
            onProgress(++done)
        }
        return StoreResult(applied, failed, problem)
    }

    // Null on success, else a sentence for the first problem.
    private suspend fun applyOne(
        key: String,
        blob: JsonObject,
        exportedAt: Long?,
    ): String? {
        if (BackupSections.policyOf(key) == StorePolicy.DeviceLocal) return null
        if (key == NOVEL_MARKS_KEY) {
            val parsed = NovelMarksBlob.parse(blob)
            return when (val merged = novelMarks.merge(parsed.records.asSequence())) {
                is Outcome.Failure -> merged.error.message
                is Outcome.Success -> if (parsed.unreadable > 0) "${parsed.unreadable} novel marks could not be read." else null
            }
        }
        val adapter = blobs.blobFor(key)
        val outcome = if (adapter != null) adapter.write(blob) else retained.put(key, blob, exportedAt)
        return (outcome as? Outcome.Failure)?.error?.message
    }
}
