package moe.boundless.data.reader.backup

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import migrations.NovelMarkEntity
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.SectionPreview
import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.MarkStyle
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.core.model.reader.storedEnum
import moe.boundless.core.model.reader.storedName

/**
 * [NovelMarksBackup] over `novelMarkEntity`. A merge is one transaction on the io dispatcher that reads the file's marks from
 * their sequence inside it, with `INSERT OR IGNORE` for the missing ones because SQLite 3.18 has no UPSERT. A preview walks the
 * same way without writing, so its counts are the merge's.
 */
internal class SqlNovelMarksBackup(
    private val database: BoundlessDatabase,
    private val dispatchers: DispatcherProvider,
    private val errorLog: ErrorLog,
) : NovelMarksBackup {
    private val backupRows = database.novelMarkBackupQueries
    private val markRows = database.novelMarkEntityQueries

    override suspend fun count(): Int =
        when (
            val counted =
                run(
                    "counting the marks",
                    READ_SENTENCE,
                    inTransaction = false,
                ) { backupRows.countAll().executeAsOne().toInt() }
        ) {
            is Outcome.Success -> counted.value
            is Outcome.Failure -> 0
        }

    override suspend fun export(): Outcome<Sequence<NovelMarkRecord>> {
        val job = currentCoroutineContext()[Job]
        return run("reading the marks", READ_SENTENCE, inTransaction = true) {
            val all = ArrayList<NovelMarkRecord>()
            var last: NovelMarkEntity? = null
            while (true) {
                job?.ensureActive()
                val after = last
                val page =
                    if (after == null) {
                        backupRows.firstPage(NovelMarksBackup.PAGE_SIZE.toLong()).executeAsList()
                    } else {
                        backupRows.pageAfter(after.sourceId, after.mangaId, after.id, NovelMarksBackup.PAGE_SIZE.toLong()).executeAsList()
                    }
                page.mapTo(all) { it.toRecord() }
                if (page.size < NovelMarksBackup.PAGE_SIZE) break
                last = page.last()
            }
            all.asSequence()
        }
    }

    override suspend fun preview(marks: Sequence<NovelMarkRecord>): Outcome<SectionPreview> {
        val job = currentCoroutineContext()[Job]
        return run("previewing a mark restore", READ_SENTENCE, inTransaction = false) {
            walk(marks, write = false, Ticker(job, { true }) {}).asPreview()
        }
    }

    override suspend fun merge(
        marks: Sequence<NovelMarkRecord>,
        onProgress: (done: Int) -> Unit,
        isActive: () -> Boolean,
    ): Outcome<NovelMarksMerge> {
        val job = currentCoroutineContext()[Job]
        return run("restoring the marks", WRITE_SENTENCE, inTransaction = true) {
            walk(marks, write = true, Ticker(job, isActive, onProgress))
        }
    }

    // The walk a preview and a merge share, so their counts are the same. [write] stores (merge) or only plans (preview).
    private fun walk(
        file: Sequence<NovelMarkRecord>,
        write: Boolean,
        ticker: Ticker,
    ): NovelMarksMerge {
        val handled = HashSet<String>()
        val inTitle = HashMap<SeriesRef, Int>()
        var added = 0
        var updated = 0
        var kept = 0
        var unreadable = 0
        ticker.start()
        for (record in file) {
            ticker.step()
            val mark = record.mark.fitted()
            when {
                !record.isReadable() -> {
                    unreadable++
                }

                !handled.add(mark.id) -> {
                    kept++
                }

                else -> {
                    val local = backupRows.updatedAtOf(mark.id).executeAsOneOrNull()
                    when {
                        local == null -> {
                            if (hasRoom(record.series, inTitle)) {
                                if (write) insert(record.series, mark)
                                added++
                            } else {
                                unreadable++
                            }
                        }

                        mark.updatedAtEpochMillis > local -> {
                            if (write) replace(mark)
                            updated++
                        }

                        else -> {
                            kept++
                        }
                    }
                }
            }
        }
        ticker.finish()
        return NovelMarksMerge(added = added, updated = updated, kept = kept, unreadable = unreadable)
    }

    // The count of a title is read once and then followed, so a long file does not count the title again for every mark.
    private fun hasRoom(
        series: SeriesRef,
        counts: MutableMap<SeriesRef, Int>,
    ): Boolean {
        val count = counts.getOrPut(series) { markRows.countForTitle(series.sourceId, series.mangaId).executeAsOne().toInt() }
        if (count >= NovelMark.MAX_PER_TITLE) return false
        counts[series] = count + 1
        return true
    }

    private fun insert(
        series: SeriesRef,
        mark: NovelMark,
    ) {
        backupRows.insertFromFile(
            series.sourceId,
            series.mangaId,
            mark.id,
            mark.chapterId,
            mark.kind.storedName,
            mark.quote,
            mark.prefix,
            mark.occurrence.toLong(),
            mark.paragraph.toLong(),
            mark.progress,
            mark.color.storedName,
            mark.style.storedName,
            mark.note,
            mark.createdAtEpochMillis,
            mark.updatedAtEpochMillis,
        )
    }

    private fun replace(mark: NovelMark) {
        backupRows.replaceFromFile(
            mark.chapterId,
            mark.kind.storedName,
            mark.quote,
            mark.prefix,
            mark.occurrence.toLong(),
            mark.paragraph.toLong(),
            mark.progress,
            mark.color.storedName,
            mark.style.storedName,
            mark.note,
            mark.createdAtEpochMillis,
            mark.updatedAtEpochMillis,
            mark.id,
        )
    }

    private suspend fun <T> run(
        what: String,
        sentence: String,
        inTransaction: Boolean,
        block: () -> T,
    ): Outcome<T> =
        withContext(dispatchers.io) {
            try {
                Outcome.Success(if (inTransaction) database.transactionWithResult { block() } else block())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                errorLog.record(
                    "The note and highlight backup could not do this: $what. ${failure.message.orEmpty()}".trim(),
                    LogLevel.Error,
                )
                Outcome.Failure(AppError.Storage(sentence))
            }
        }

    private fun NovelMarkEntity.toRecord(): NovelMarkRecord =
        NovelMarkRecord(
            series = SeriesRef(sourceId, mangaId),
            mark =
                NovelMark(
                    id = id,
                    chapterId = chapterId,
                    kind = storedEnum(kind, MarkKind.Highlight),
                    quote = quote,
                    prefix = prefix,
                    occurrence = occurrence.toInt().coerceAtLeast(0),
                    paragraph = paragraph.toInt().coerceAtLeast(0),
                    progress = progress.coerceIn(0.0, 1.0),
                    color = storedEnum(color, MarkColor.Yellow),
                    style = storedEnum(style, MarkStyle.Highlighter),
                    note = note,
                    createdAtEpochMillis = createdAtEpochMillis,
                    updatedAtEpochMillis = updatedAtEpochMillis,
                ),
        )

    private fun NovelMarkRecord.isReadable(): Boolean = series.sourceId.isNotEmpty() && series.mangaId.isNotEmpty() && mark.id.isNotEmpty()

    // A mark is held to the limits the reader keeps, so a file cannot store what the reader could not.
    private fun NovelMark.fitted(): NovelMark =
        copy(
            occurrence = occurrence.coerceAtLeast(0),
            paragraph = paragraph.coerceAtLeast(0),
            progress = if (progress.isNaN()) 0.0 else progress.coerceIn(0.0, 1.0),
            note = note.take(NovelMark.NOTE_MAX),
        )

    /** Counts the marks done and, every checkpoint, asks whether to stop and reports progress. A stop rolls the transaction back. */
    private class Ticker(
        private val job: Job?,
        private val isActive: () -> Boolean,
        private val onProgress: (done: Int) -> Unit,
    ) {
        private var done = 0
        private var reported = 0

        fun start() = ensureActive()

        fun step() {
            done++
            if (done % NovelMarksBackup.CHECKPOINT == 0) checkpoint()
        }

        fun finish() = checkpoint()

        private fun checkpoint() {
            ensureActive()
            if (done != reported) {
                reported = done
                onProgress(done)
            }
        }

        private fun ensureActive() {
            if (job?.isActive == false || !isActive()) throw CancellationException(CANCELLED)
        }
    }

    private companion object {
        const val READ_SENTENCE = "Your notes and highlights could not be read for the backup. Try again."
        const val WRITE_SENTENCE = "Your notes and highlights could not be restored from the backup. Try again."
        const val CANCELLED = "The note and highlight backup was cancelled."
    }
}
