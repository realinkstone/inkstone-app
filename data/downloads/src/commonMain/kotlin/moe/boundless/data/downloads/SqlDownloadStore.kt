package moe.boundless.data.downloads

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOne
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.downloads.DownloadFailure
import moe.boundless.core.model.downloads.DownloadFailureKind
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadTrigger

/** [DownloadStore] over `downloadEntity`, `downloadEverEntity` and `downloadQueueStateEntity`. */
internal class SqlDownloadStore(
    database: BoundlessDatabase,
    private val dispatchers: DispatcherProvider,
    private val errorLog: ErrorLog,
) : DownloadStore {
    private val db = database
    private val rows = database.downloadEntityQueries

    override fun observeQueue(): Flow<List<DownloadRecord>> =
        rows
            .selectQueue(::record)
            .asFlow()
            .mapToList(dispatchers.io)
            // The failed rows are read in the same pass as the queue, so one page never shows a chapter twice.
            .map { queued -> queued + rows.selectFailed(::record).executeAsList() }
            .guarded("watching the download queue", emptyList())

    override fun observeSeries(series: SeriesRef): Flow<List<DownloadRecord>> =
        rows
            .selectForSeries(series.sourceId, series.mangaId, ::record)
            .asFlow()
            .mapToList(dispatchers.io)
            .guarded("watching the downloads of a title", emptyList())

    override fun observeCompletedCounts(): Flow<Map<SeriesRef, Int>> =
        rows
            .selectCompletedCounts { sourceId, mangaId, chapters -> SeriesRef(sourceId, mangaId) to chapters.toInt() }
            .asFlow()
            .mapToList(dispatchers.io)
            .map { it.toMap() }
            .distinctUntilChanged()
            .guarded("watching the download counts", emptyMap())

    override fun observeTitles(): Flow<List<DownloadedTitle>> =
        rows
            .selectTitleTotals { sourceId, mangaId, title, cover, chapters, bytes, lastAt ->
                DownloadedTitle(SeriesRef(sourceId, mangaId), title, cover, chapters.toInt(), bytes, lastAt ?: 0L)
            }.asFlow()
            .mapToList(dispatchers.io)
            .guarded("watching the downloaded titles", emptyList())

    override fun observeTotalBytes(): Flow<Long> =
        rows
            .totalBytes()
            .asFlow()
            .mapToOne(dispatchers.io)
            .guarded("watching the download size", 0L)

    override fun observePaused(): Flow<Boolean> =
        rows
            .selectPaused()
            .asFlow()
            .mapToOne(dispatchers.io)
            .map { it != 0L }
            .guarded("watching Pause All", false)

    override suspend fun record(chapter: ChapterRef): DownloadRecord? =
        read("reading a download", null) {
            rows.selectOne(chapter.series.sourceId, chapter.series.mangaId, chapter.chapterId, ::record).executeAsOneOrNull()
        }

    override suspend fun queue(): List<DownloadRecord> =
        read("reading the download queue", emptyList()) {
            rows.selectQueue(::record).executeAsList()
        }

    override suspend fun failed(): List<DownloadRecord> =
        read("reading the failed downloads", emptyList()) {
            rows.selectFailed(::record).executeAsList()
        }

    override suspend fun completed(): List<DownloadRecord> =
        read("reading the completed downloads", emptyList()) {
            rows.selectCompleted(::record).executeAsList()
        }

    override suspend fun all(): List<DownloadRecord> =
        read("reading the downloads", emptyList()) { rows.selectAll(::record).executeAsList() }

    override suspend fun hasEverDownloaded(series: SeriesRef): Boolean =
        read("reading the titles ever downloaded", false) {
            rows.isEver(series.sourceId, series.mangaId).executeAsOne() >
                0L
        }

    override suspend fun everDownloaded(): Set<SeriesRef> =
        read("reading the titles ever downloaded", emptySet()) {
            rows
                .selectEver {
                    sourceId,
                    mangaId,
                    ->
                    SeriesRef(sourceId, mangaId)
                }.executeAsList()
                .toSet()
        }

    override suspend fun isPaused(): Boolean = read("reading Pause All", false) { rows.selectPaused().executeAsOne() != 0L }

    override suspend fun enqueue(record: DownloadRecord): Boolean =
        write("queueing a download", false) {
            db.transactionWithResult {
                val existing = rows.selectOne(record.sourceId(), record.mangaId(), record.chapter.chapterId, ::record).executeAsOneOrNull()
                // A chapter that gave up is armed again by a person, not by the next automatic request.
                val rearm = existing?.status == DownloadStatus.Failed && record.trigger == DownloadTrigger.Manual
                if (existing != null && !rearm) return@transactionWithResult false
                insertQueued(record)
                true
            }
        }

    override suspend fun enqueueMissing(records: List<DownloadRecord>): Int =
        write("queueing downloads", 0) {
            db.transactionWithResult {
                val known = HashSet<String>()
                for (series in records.map { it.chapter.series }.distinct()) {
                    rows.selectForSeries(series.sourceId, series.mangaId, ::record).executeAsList().mapTo(known) { it.key }
                }
                var queued = 0
                for (record in records) {
                    if (!known.add(record.key)) continue
                    insertQueued(record)
                    queued++
                }
                queued
            }
        }

    private fun insertQueued(record: DownloadRecord) {
        val position = rows.maxQueuePosition().executeAsOne() + 1L
        rows.insertRecord(
            sourceId = record.sourceId(),
            mangaId = record.mangaId(),
            chapterId = record.chapter.chapterId,
            mangaTitle = record.mangaTitle,
            chapterLabel = record.chapterLabel,
            coverUrl = record.coverUrl,
            triggerKind = record.trigger.storedName,
            status = DownloadStatus.Queued.storedName,
            pageCount = null,
            downloadedPageCount = 0L,
            byteSize = 0L,
            errorMessage = null,
            queuedAtEpochMillis = record.queuedAtEpochMillis,
            completedAtEpochMillis = null,
            scrambled = 0L,
            queuePosition = position,
        )
        if (record.trigger == DownloadTrigger.Manual) rows.insertEver(record.sourceId(), record.mangaId())
    }

    override suspend fun setStatus(
        chapter: ChapterRef,
        status: DownloadStatus,
        error: String?,
    ) {
        write("updating a download", Unit) {
            rows.updateStatus(status.storedName, error, chapter.series.sourceId, chapter.series.mangaId, chapter.chapterId)
        }
    }

    override suspend fun setPages(
        chapter: ChapterRef,
        pageCount: Int,
        scrambled: Boolean,
    ) {
        write("updating a download", Unit) {
            rows.updatePageCount(
                pageCount.toLong(),
                if (scrambled) 1L else 0L,
                chapter.series.sourceId,
                chapter.series.mangaId,
                chapter.chapterId,
            )
        }
    }

    override suspend fun setProgress(
        chapter: ChapterRef,
        downloadedPages: Int,
    ) {
        write("updating a download", Unit) {
            rows.updateProgress(downloadedPages.toLong(), chapter.series.sourceId, chapter.series.mangaId, chapter.chapterId)
        }
    }

    override suspend fun complete(
        chapter: ChapterRef,
        bytes: Long,
        atEpochMillis: Long,
    ) {
        write("completing a download", Unit) {
            db.transaction {
                rows.markCompleted(bytes, atEpochMillis, chapter.series.sourceId, chapter.series.mangaId, chapter.chapterId)
                rows.insertEver(chapter.series.sourceId, chapter.series.mangaId)
            }
        }
    }

    override suspend fun fail(
        chapter: ChapterRef,
        message: String,
        bytes: Long,
        failure: DownloadFailure?,
    ) {
        write("failing a download", Unit) {
            rows.markFailed(
                bytes,
                message,
                failure?.kind?.storedName,
                (failure?.attemptCount ?: 0).toLong(),
                failure?.nextRetryAtEpochMillis,
                chapter.series.sourceId,
                chapter.series.mangaId,
                chapter.chapterId,
            )
        }
    }

    override suspend fun requeue(chapter: ChapterRef): Boolean = armAgain(chapter, keepRetries = false)

    override suspend fun requeueForRetry(chapter: ChapterRef): Boolean = armAgain(chapter, keepRetries = true)

    override suspend fun forgetRetry(chapter: ChapterRef) {
        write("clearing the retry of a download", Unit) {
            rows.forgetRetry(chapter.series.sourceId, chapter.series.mangaId, chapter.chapterId)
        }
    }

    // A failed chapter goes to the back of the queue. [keepRetries] keeps the automatic retries it has spent (its retry came due) and
    // otherwise they start over (the reader asked).
    private suspend fun armAgain(
        chapter: ChapterRef,
        keepRetries: Boolean,
    ): Boolean =
        write("queueing a download again", false) {
            db.transactionWithResult {
                val existing =
                    rows
                        .selectOne(
                            chapter.series.sourceId,
                            chapter.series.mangaId,
                            chapter.chapterId,
                            ::record,
                        ).executeAsOneOrNull()
                if (existing == null || existing.status != DownloadStatus.Failed) return@transactionWithResult false
                val position = rows.maxQueuePosition().executeAsOne() + 1L
                if (keepRetries) {
                    rows.requeueForRetry(position, chapter.series.sourceId, chapter.series.mangaId, chapter.chapterId)
                } else {
                    rows.requeueFailed(position, chapter.series.sourceId, chapter.series.mangaId, chapter.chapterId)
                }
                true
            }
        }

    override suspend fun reorder(orderedKeys: List<String>) {
        write("reordering the download queue", Unit) {
            db.transaction {
                val current = rows.selectQueue(::record).executeAsList()
                val keys = current.map { it.key }
                // A stale call against an order that has since changed.
                if (orderedKeys.size != keys.size || orderedKeys.toSet() != keys.toSet()) return@transaction
                val byKey = current.associateBy { it.key }
                orderedKeys.forEachIndexed { index, key ->
                    val chapter = byKey.getValue(key).chapter
                    rows.setQueuePosition((index + 1).toLong(), chapter.series.sourceId, chapter.series.mangaId, chapter.chapterId)
                }
            }
        }
    }

    override suspend fun setPaused(paused: Boolean) {
        write("setting Pause All", Unit) { rows.setPaused(if (paused) 1L else 0L) }
    }

    override suspend fun repairAfterLaunch() {
        write("repairing the downloads", Unit) { rows.demoteInterrupted() }
    }

    override suspend fun remove(chapter: ChapterRef) {
        write("removing a download", Unit) { rows.deleteOne(chapter.series.sourceId, chapter.series.mangaId, chapter.chapterId) }
    }

    override suspend fun removeSeries(series: SeriesRef) {
        write("removing the downloads of a title", Unit) { rows.deleteForSeries(series.sourceId, series.mangaId) }
    }

    override suspend fun clear() {
        write("removing every download", Unit) {
            db.transaction {
                rows.deleteAll()
                rows.deleteAllEver()
            }
        }
    }

    override suspend fun adopt(records: List<DownloadRecord>): Int =
        write("restoring the downloads", 0) {
            db.transactionWithResult {
                var added = 0
                for (record in records) {
                    if (rows.selectOne(record.sourceId(), record.mangaId(), record.chapter.chapterId, ::record).executeAsOneOrNull() !=
                        null
                    ) {
                        continue
                    }
                    rows.insertRecordIfMissing(
                        sourceId = record.sourceId(),
                        mangaId = record.mangaId(),
                        chapterId = record.chapter.chapterId,
                        mangaTitle = record.mangaTitle,
                        chapterLabel = record.chapterLabel,
                        coverUrl = record.coverUrl,
                        triggerKind = record.trigger.storedName,
                        status = record.status.storedName,
                        pageCount = record.pageCount?.toLong(),
                        downloadedPageCount = record.downloadedPageCount.toLong(),
                        byteSize = record.byteSize,
                        errorMessage = record.errorMessage,
                        queuedAtEpochMillis = record.queuedAtEpochMillis,
                        completedAtEpochMillis = record.completedAtEpochMillis,
                        scrambled = if (record.scrambled) 1L else 0L,
                        queuePosition = null,
                    )
                    if (record.status == DownloadStatus.Completed ||
                        record.trigger == DownloadTrigger.Manual
                    ) {
                        rows.insertEver(record.sourceId(), record.mangaId())
                    }
                    added++
                }
                added
            }
        }

    private suspend fun <T> read(
        what: String,
        fallback: T,
        block: () -> T,
    ): T =
        try {
            withContext(dispatchers.io) { block() }
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            errorLog.record("Downloads: $what failed. ${e.message}", LogLevel.Warning)
            fallback
        }

    private suspend fun <T> write(
        what: String,
        fallback: T,
        block: () -> T,
    ): T = read(what, fallback, block)

    private fun <T> Flow<T>.guarded(
        what: String,
        fallback: T,
    ): Flow<T> =
        catch { e ->
            if (e is CancellationException) throw e
            errorLog.record("Downloads: $what failed. ${e.message}", LogLevel.Warning)
            emit(fallback)
        }

    private fun DownloadRecord.sourceId(): String = chapter.series.sourceId

    private fun DownloadRecord.mangaId(): String = chapter.series.mangaId

    @Suppress("LongParameterList")
    private fun record(
        sourceId: String,
        mangaId: String,
        chapterId: String,
        mangaTitle: String,
        chapterLabel: String,
        coverUrl: String?,
        triggerKind: String,
        status: String,
        pageCount: Long?,
        downloadedPageCount: Long,
        byteSize: Long,
        errorMessage: String?,
        queuedAtEpochMillis: Long,
        completedAtEpochMillis: Long?,
        scrambled: Long,
        queuePosition: Long?,
        failureKind: String?,
        attemptCount: Long,
        nextRetryAtEpochMillis: Long?,
    ): DownloadRecord =
        DownloadRecord(
            chapter = ChapterRef(SeriesRef(sourceId, mangaId), chapterId),
            mangaTitle = mangaTitle,
            chapterLabel = chapterLabel,
            coverUrl = coverUrl,
            trigger = DownloadTrigger.of(triggerKind, DownloadTrigger.Manual),
            status = DownloadStatus.of(status, DownloadStatus.Failed),
            pageCount = pageCount?.toInt(),
            downloadedPageCount = downloadedPageCount.toInt(),
            byteSize = byteSize,
            errorMessage = errorMessage,
            queuedAtEpochMillis = queuedAtEpochMillis,
            completedAtEpochMillis = completedAtEpochMillis,
            scrambled = scrambled != 0L,
            failureKind = DownloadFailureKind.of(failureKind),
            attemptCount = attemptCount.toInt(),
            nextRetryAtEpochMillis = nextRetryAtEpochMillis,
        )
}
