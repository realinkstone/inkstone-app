package moe.boundless.data.library.backup.history

import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.ImportedNumbers
import moe.boundless.core.model.backup.ReadMarkGroup
import moe.boundless.core.model.backup.SectionPreview
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.data.library.backup.library.StopCheck
import moe.boundless.data.library.history.insertRecord
import moe.boundless.data.library.history.toRecord
import moe.boundless.data.library.sql.SeriesStats

/**
 * [HistoryBackup] over the history, bank, read mark and imported number tables (backup design 4.1 and 6.3). A merge is one
 * SQLite transaction on the io dispatcher that reads the file's sequences inside it, so a failure or a cancellation leaves the
 * tables as they were. The rules live in [HistoryLedger], which a preview shares; the maintained columns of a saved title come
 * from [SeriesStats], the only code that computes them.
 */
internal class SqlHistoryBackup(
    database: BoundlessDatabase,
    dispatchers: DispatcherProvider,
    errorLog: ErrorLog,
    private val stats: SeriesStats = SeriesStats(database),
    private val cap: Int = HistoryBackup.MAX_ROWS,
) : HistoryBackup {
    private val access = HistoryBackupAccess(database, dispatchers, errorLog, subject = "reading history")
    private val rows = database.readingHistoryEntityQueries
    private val bank = database.historyBankEntityQueries
    private val marks = database.readChapterEntityQueries
    private val numbers = database.importedChapterNumberEntityQueries
    private val backup = database.historyBackupQueries

    override suspend fun counts(): HistoryBackupCounts =
        access.scanOr("counting the history", HistoryBackupCounts(history = 0, readMarks = 0, importedNumbers = 0)) {
            HistoryBackupCounts(
                history = rows.countAll().executeAsOne().toInt(),
                readMarks = backup.countReadMarks().executeAsOne().toInt(),
                importedNumbers = numbers.countAll().executeAsOne().toInt(),
            )
        }

    override suspend fun bankedMs(): Outcome<Long> = access.read("reading the bank") { bank.selectBank().executeAsOne() }

    override fun exportHistory(): Flow<Outcome<List<HistoryRecord>>> =
        flow {
            when (val read = access.read("reading the history") { backup.selectAllForExport().executeAsList().map { it.toRecord() } }) {
                is Outcome.Failure -> emit(read)
                is Outcome.Success -> for (page in read.value.chunked(HistoryBackup.PAGE_SIZE)) emit(Outcome.Success(page))
            }
        }

    override fun exportReadMarks(): Flow<Outcome<List<ReadMarkGroup>>> =
        pagesOfTitles("reading the read chapters", ::markTitles) { series ->
            ReadMarkGroup(series, backup.markIdsOf(series.sourceId, series.mangaId).executeAsList())
        }

    override fun exportReadMarkTimes(): Flow<Outcome<List<ReadMarkTimes>>> =
        pagesOfTitles("reading the read chapters", ::markTitles) { series ->
            val rows = backup.markTimesOf(series.sourceId, series.mangaId).executeAsList()
            ReadMarkTimes(series, rows.associate { it.chapterId to it.readAtEpochMillis })
        }

    override fun exportImportedNumbers(): Flow<Outcome<List<ImportedNumbers>>> =
        pagesOfTitles("reading the imported chapter numbers", ::numberTitles) { series ->
            ImportedNumbers(series, numbers.selectForSeries(series.sourceId, series.mangaId).executeAsList())
        }

    override suspend fun preview(
        history: Sequence<HistoryRecord>,
        readMarks: Sequence<ReadMarkGroup>,
        importedNumbers: Sequence<ImportedNumbers>,
        bankedMs: Long,
    ): Outcome<SectionPreview> {
        val stop = StopCheck(currentCoroutineContext()[Job]) { true }
        return access.scan("previewing a history restore") {
            val ticker = BackupTicker(stop) {}
            val plannedMarks =
                PlannedItems { series ->
                    marks.selectIdsForSeries(series.sourceId, series.mangaId).executeAsList().toHashSet()
                }
            val plannedNumbers =
                PlannedItems { series ->
                    numbers.selectForSeries(series.sourceId, series.mangaId).executeAsList().toHashSet()
                }
            walk(history, readMarks, importedNumbers, ticker, write = false, plannedMarks::isNew, plannedNumbers::isNew).asPreview()
        }
    }

    override suspend fun merge(
        history: Sequence<HistoryRecord>,
        readMarks: Sequence<ReadMarkGroup>,
        importedNumbers: Sequence<ImportedNumbers>,
        bankedMs: Long,
        onProgress: (done: Int) -> Unit,
        isActive: () -> Boolean,
    ): Outcome<HistoryMerge> {
        val stop = StopCheck(currentCoroutineContext()[Job], isActive)
        return access.write("restoring the history") {
            val ticker = BackupTicker(stop, onProgress)
            // The bank is raised first, so the time the cap then banks comes on top of the larger of the two.
            if (bankedMs > bank.selectBank().executeAsOne()) bank.setBank(bankedMs)
            walk(
                history,
                readMarks,
                importedNumbers,
                ticker,
                write = true,
                { series, id -> marks.insertRead(series.sourceId, series.mangaId, id, 0L).value > 0L },
                { series, key -> numbers.insertNumber(series.sourceId, series.mangaId, key).value > 0L },
            )
        }
    }

    // The walk a preview and a merge share, so the counts are the same. Only the merge ([write]) writes; a preview plans.
    private fun walk(
        history: Sequence<HistoryRecord>,
        readMarks: Sequence<ReadMarkGroup>,
        importedNumbers: Sequence<ImportedNumbers>,
        ticker: BackupTicker,
        write: Boolean,
        markIsNew: (SeriesRef, String) -> Boolean,
        numberIsNew: (SeriesRef, Long) -> Boolean,
    ): HistoryMerge {
        ticker.start()
        val ledger =
            HistoryLedger(
                backup.selectKeys().executeAsList().map {
                    HistoryKey(it.sourceId, it.mangaId, it.chapterId) to
                        it.timestampEpochMillis
                },
            )
        var added = 0
        var updated = 0
        var unchanged = 0
        var unreadable = 0
        for (record in history) {
            ticker.step()
            when (ledger.judge(record)) {
                HistoryVerdict.Unreadable -> {
                    unreadable++
                }

                HistoryVerdict.Add -> {
                    added++
                    if (write) rows.insertRecord(record.forInsert())
                }

                HistoryVerdict.Replace -> {
                    updated++
                    if (write) replace(record)
                }

                HistoryVerdict.Keep -> {
                    unchanged++
                }
            }
        }
        val cut = ledger.cut(cap)
        if (write) applyCut(cut)

        val markTally = GroupTally()
        for (group in readMarks) {
            markTally.visit(group.series, group.chapterIds, ticker, readable = { it.isNotEmpty() }) { id -> markIsNew(group.series, id) }
        }
        val numberTally = GroupTally()
        for (group in importedNumbers) {
            numberTally.visit(group.series, group.numberKeys, ticker, readable = { true }) { key -> numberIsNew(group.series, key) }
        }
        ticker.finish()
        if (write) for (series in ledger.touchedSeries(cut) + markTally.changed) stats.refresh(series)
        return HistoryMerge(
            historyAdded = added - cut.dropped.adds,
            historyUpdated = updated - cut.dropped.replaces,
            historyUnchanged = unchanged - cut.dropped.keeps,
            historyDropped = cut.dropped.total,
            readMarksAdded = markTally.added,
            readMarksUnchanged = markTally.unchanged,
            numbersAdded = numberTally.added,
            numbersUnchanged = numberTally.unchanged,
            unreadable = unreadable + markTally.unreadable + numberTally.unreadable,
        )
    }

    // A row the file brings: no rating, because the file has none, and a time that cannot lower a total.
    private fun HistoryRecord.forInsert(): HistoryRecord =
        copy(progressFraction = progressFraction.asFraction(), timeReadMs = timeReadMs.coerceAtLeast(0L), contentRating = null)

    // The labels, number, progress and both times come from the file; the time is the larger; cover, index and rating stay.
    private fun replace(record: HistoryRecord) {
        backup.replaceFromFile(
            sourceLabel = record.sourceLabel,
            title = record.title,
            subtitle = record.chapterLabel,
            chapterNumber = record.chapterNumber,
            progressFraction = record.progressFraction.asFraction(),
            timeReadMs = record.timeReadMs.coerceAtLeast(0L),
            isNovel = if (record.isNovel) 1L else 0L,
            timestamp = record.timestampEpochMillis,
            updatedAt = record.updatedAtEpochMillis,
            sourceId = record.series.sourceId,
            mangaId = record.series.mangaId,
            chapterId = record.chapterId,
        )
    }

    // A local row the cap pushes out moves its time to the bank, as the recorder does; a row only the file brought is dropped.
    private fun applyCut(cut: HistoryCut) {
        var banked = 0L
        for (key in cut.local) {
            val row = rows.selectOne(key.sourceId, key.mangaId, key.chapterId).executeAsOneOrNull() ?: continue
            banked += row.timeReadMs
            rows.deleteOne(key.sourceId, key.mangaId, key.chapterId)
        }
        if (banked > 0L) bank.addToBank(banked)
        for (key in cut.incoming) rows.deleteOne(key.sourceId, key.mangaId, key.chapterId)
    }

    private fun markTitles(after: SeriesRef?): List<SeriesRef> =
        if (after == null) {
            backup.firstMarkTitles(HistoryBackup.TITLES_PER_PAGE.toLong()).executeAsList().map { SeriesRef(it.sourceId, it.mangaId) }
        } else {
            backup
                .markTitlesAfter(after.sourceId, after.mangaId, HistoryBackup.TITLES_PER_PAGE.toLong())
                .executeAsList()
                .map { SeriesRef(it.sourceId, it.mangaId) }
        }

    private fun numberTitles(after: SeriesRef?): List<SeriesRef> =
        if (after == null) {
            numbers.firstTitles(HistoryBackup.TITLES_PER_PAGE.toLong()).executeAsList().map { SeriesRef(it.sourceId, it.mangaId) }
        } else {
            numbers
                .titlesAfter(after.sourceId, after.mangaId, HistoryBackup.TITLES_PER_PAGE.toLong())
                .executeAsList()
                .map { SeriesRef(it.sourceId, it.mangaId) }
        }

    // Pages of whole titles by primary key: each page in one transaction, the next starting after the last title, not an offset.
    private fun <T> pagesOfTitles(
        what: String,
        titles: (SeriesRef?) -> List<SeriesRef>,
        load: (SeriesRef) -> T,
    ): Flow<Outcome<List<T>>> =
        flow {
            var after: SeriesRef? = null
            while (true) {
                val cursor = after
                when (val read = access.read(what) { titles(cursor).let { page -> page to page.map(load) } }) {
                    is Outcome.Failure -> {
                        emit(read)
                        return@flow
                    }

                    is Outcome.Success -> {
                        val (page, items) = read.value
                        if (page.isEmpty()) return@flow
                        emit(Outcome.Success(items))
                        if (page.size < HistoryBackup.TITLES_PER_PAGE) return@flow
                        after = page.last()
                    }
                }
            }
        }
}

/** A reader can overshoot by a rounding error and a broken file can hold NaN, and the column is never null. */
private fun Double.asFraction(): Double = if (isNaN()) 0.0 else coerceIn(0.0, 1.0)
