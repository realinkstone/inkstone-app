package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.downloads.DownloadFailure
import moe.boundless.core.model.downloads.DownloadKey
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadTrigger
import moe.boundless.data.downloads.DownloadQueue
import moe.boundless.data.downloads.DownloadRequest
import moe.boundless.data.downloads.DownloadStore
import moe.boundless.data.downloads.DownloadedTitle

/** A [DownloadStore] in memory, following the same rules as the SQL one, so a state holder can be tested without a database. */
public class FakeDownloadStore : DownloadStore {
    private val rows = MutableStateFlow<List<DownloadRecord>>(emptyList())
    private val order = MutableStateFlow<List<String>>(emptyList())
    private val paused = MutableStateFlow(false)
    private val ever = MutableStateFlow<Set<SeriesRef>>(emptySet())

    /** Puts a record straight in, as if the engine had written it. A record that is not finished joins the queue. */
    public fun seed(record: DownloadRecord) {
        rows.value = rows.value.filterNot { it.key == record.key } + record
        order.value = order.value.filterNot { it == record.key }
        if (record.status == DownloadStatus.Queued || record.status == DownloadStatus.Downloading ||
            record.status == DownloadStatus.Paused
        ) {
            order.value = order.value + record.key
        }
        if (record.status == DownloadStatus.Completed) ever.value = ever.value + record.chapter.series
    }

    private fun change(
        chapter: ChapterRef,
        update: (DownloadRecord) -> DownloadRecord,
    ) {
        rows.value = rows.value.map { if (it.chapter == chapter) update(it) else it }
    }

    private fun queued(): List<DownloadRecord> = order.value.mapNotNull { key -> rows.value.firstOrNull { it.key == key } }

    private fun failedRows(): List<DownloadRecord> = rows.value.filter { it.status == DownloadStatus.Failed }

    override fun observeQueue(): Flow<List<DownloadRecord>> = combineLatest { queued() + failedRows() }

    override fun observeSeries(series: SeriesRef): Flow<List<DownloadRecord>> =
        rows
            .map { list ->
                list
                    .filter {
                        it.chapter.series == series
                    }.sortedBy { it.chapter.chapterId }
            }.distinctUntilChanged()

    /** How many collectors the completed counts have right now. */
    public var completedCountCollectors: Int = 0
        private set

    override fun observeCompletedCounts(): Flow<Map<SeriesRef, Int>> =
        rows
            .map { list ->
                list
                    .filter {
                        it.isCompleted
                    }.groupingBy { it.chapter.series }
                    .eachCount()
            }.distinctUntilChanged()
            .onStart { completedCountCollectors += 1 }
            .onCompletion { completedCountCollectors -= 1 }

    override fun observeTitles(): Flow<List<DownloadedTitle>> =
        rows
            .map { list ->
                list
                    .filter { it.isCompleted }
                    .groupBy { it.chapter.series }
                    .map { (series, chapters) ->
                        DownloadedTitle(
                            series,
                            chapters.first().mangaTitle,
                            chapters.first().coverUrl,
                            chapters.size,
                            chapters.sumOf { it.byteSize },
                            chapters.maxOf { it.completedAtEpochMillis ?: 0L },
                        )
                    }.sortedByDescending { it.lastAtEpochMillis }
            }.distinctUntilChanged()

    override fun observeTotalBytes(): Flow<Long> =
        rows
            .map { list ->
                list
                    .filter {
                        it.isCompleted
                    }.sumOf { it.byteSize }
            }.distinctUntilChanged()

    override fun observePaused(): Flow<Boolean> = paused

    private fun <T> combineLatest(build: () -> T): Flow<T> =
        kotlinx.coroutines.flow
            .combine(rows, order) { _, _ -> build() }
            .distinctUntilChanged()

    override suspend fun record(chapter: ChapterRef): DownloadRecord? = rows.value.firstOrNull { it.chapter == chapter }

    override suspend fun queue(): List<DownloadRecord> = queued()

    override suspend fun failed(): List<DownloadRecord> = failedRows()

    override suspend fun completed(): List<DownloadRecord> = rows.value.filter { it.isCompleted }

    override suspend fun all(): List<DownloadRecord> = rows.value

    override suspend fun hasEverDownloaded(series: SeriesRef): Boolean = series in ever.value

    override suspend fun everDownloaded(): Set<SeriesRef> = ever.value

    override suspend fun isPaused(): Boolean = paused.value

    override suspend fun enqueue(record: DownloadRecord): Boolean {
        val existing = rows.value.firstOrNull { it.key == record.key }
        if (existing != null && (existing.status != DownloadStatus.Failed || record.trigger != DownloadTrigger.Manual)) return false
        rows.value = rows.value.filterNot { it.key == record.key } + record.copy(status = DownloadStatus.Queued, errorMessage = null)
        order.value = order.value.filterNot { it == record.key } + record.key
        if (record.trigger == DownloadTrigger.Manual) ever.value = ever.value + record.chapter.series
        return true
    }

    override suspend fun enqueueMissing(records: List<DownloadRecord>): Int = records.count { record(it.chapter) == null && enqueue(it) }

    override suspend fun setStatus(
        chapter: ChapterRef,
        status: DownloadStatus,
        error: String?,
    ): Unit = change(chapter) { it.copy(status = status, errorMessage = error) }

    override suspend fun setPages(
        chapter: ChapterRef,
        pageCount: Int,
        scrambled: Boolean,
    ): Unit = change(chapter) { it.copy(pageCount = pageCount, scrambled = scrambled) }

    override suspend fun setProgress(
        chapter: ChapterRef,
        downloadedPages: Int,
    ): Unit = change(chapter) { it.copy(downloadedPageCount = downloadedPages) }

    override suspend fun complete(
        chapter: ChapterRef,
        bytes: Long,
        atEpochMillis: Long,
    ) {
        change(chapter) {
            it.copy(
                status = DownloadStatus.Completed,
                byteSize = bytes,
                completedAtEpochMillis = atEpochMillis,
                errorMessage = null,
                failureKind = null,
                attemptCount = 0,
                nextRetryAtEpochMillis = null,
            )
        }
        order.value = order.value.filterNot { it == DownloadKey.of(chapter) }
        ever.value = ever.value + chapter.series
    }

    override suspend fun fail(
        chapter: ChapterRef,
        message: String,
        bytes: Long,
        failure: DownloadFailure?,
    ) {
        change(chapter) {
            it.copy(
                status = DownloadStatus.Failed,
                byteSize = bytes,
                errorMessage = message,
                failureKind = failure?.kind,
                attemptCount = failure?.attemptCount ?: 0,
                nextRetryAtEpochMillis = failure?.nextRetryAtEpochMillis,
            )
        }
        order.value = order.value.filterNot { it == DownloadKey.of(chapter) }
    }

    override suspend fun requeue(chapter: ChapterRef): Boolean =
        armAgain(chapter) {
            it.copy(
                status = DownloadStatus.Queued,
                errorMessage = null,
                failureKind = null,
                attemptCount = 0,
                nextRetryAtEpochMillis = null,
            )
        }

    override suspend fun requeueForRetry(chapter: ChapterRef): Boolean =
        armAgain(chapter) { it.copy(status = DownloadStatus.Queued, errorMessage = null, nextRetryAtEpochMillis = null) }

    override suspend fun forgetRetry(chapter: ChapterRef) {
        change(chapter) {
            if (it.status == DownloadStatus.Failed) it.copy(failureKind = null, attemptCount = 0, nextRetryAtEpochMillis = null) else it
        }
    }

    private suspend fun armAgain(
        chapter: ChapterRef,
        update: (DownloadRecord) -> DownloadRecord,
    ): Boolean {
        val existing = record(chapter)
        if (existing == null || existing.status != DownloadStatus.Failed) return false
        change(chapter, update)
        order.value = order.value + existing.key
        return true
    }

    override suspend fun reorder(orderedKeys: List<String>) {
        if (orderedKeys.size == order.value.size && orderedKeys.toSet() == order.value.toSet()) order.value = orderedKeys
    }

    override suspend fun setPaused(paused: Boolean) {
        this.paused.value = paused
    }

    override suspend fun repairAfterLaunch() {
        rows.value =
            rows.value.map {
                if (it.status == DownloadStatus.Downloading ||
                    it.status == DownloadStatus.Paused
                ) {
                    it.copy(status = DownloadStatus.Queued)
                } else {
                    it
                }
            }
    }

    override suspend fun remove(chapter: ChapterRef) {
        rows.value = rows.value.filterNot { it.chapter == chapter }
        order.value = order.value.filterNot { it == DownloadKey.of(chapter) }
    }

    override suspend fun removeSeries(series: SeriesRef) {
        val gone =
            rows.value
                .filter { it.chapter.series == series }
                .map { it.key }
                .toSet()
        rows.value = rows.value.filterNot { it.key in gone }
        order.value = order.value.filterNot { it in gone }
    }

    override suspend fun clear() {
        rows.value = emptyList()
        order.value = emptyList()
        ever.value = emptySet()
    }

    override suspend fun adopt(records: List<DownloadRecord>): Int {
        var added = 0
        for (record in records) {
            if (rows.value.any { it.key == record.key }) continue
            rows.value = rows.value + record
            added++
        }
        return added
    }
}

/** A [DownloadQueue] that writes to a [FakeDownloadStore] and remembers what it was asked, so a screen's downloads can be followed. */
public class FakeDownloadQueue(
    private val store: FakeDownloadStore,
) : DownloadQueue {
    /** Every batch of requests, manual and automatic, in order. */
    public val requested: MutableList<List<DownloadRequest>> = mutableListOf()

    /** Every chapter deleted or cancelled, in order. */
    public val deleted: MutableList<ChapterRef> = mutableListOf()

    override suspend fun download(requests: List<DownloadRequest>) {
        requested += requests
        for (request in requests) store.enqueue(request.toRecord(DownloadTrigger.Manual))
    }

    override suspend fun autoDownload(
        requests: List<DownloadRequest>,
        fromLibraryUpdate: Boolean,
    ) {
        requested += requests
        for (request in requests) store.enqueue(request.toRecord(DownloadTrigger.Automatic))
    }

    override suspend fun cancel(chapter: ChapterRef) {
        deleted += chapter
        store.remove(chapter)
    }

    override suspend fun delete(chapters: List<ChapterRef>) {
        for (chapter in chapters) cancel(chapter)
    }

    private fun DownloadRequest.toRecord(trigger: DownloadTrigger) = DownloadRecord(chapter, mangaTitle, chapterLabel, coverUrl, trigger)
}
