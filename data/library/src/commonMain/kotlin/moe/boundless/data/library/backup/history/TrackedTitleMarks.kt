package moe.boundless.data.library.backup.history

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.BookmarkedTitles
import moe.boundless.data.library.TitleMarks

/**
 * [TitleMarks] over the two tables that hold the facts: the Tracked chip lists the titles with a tracker link, the Downloaded chip the
 * titles with a completed download (one grouped read of `downloadEntity`, which the download queue keeps, so the library needs no
 * module of the downloads). A read that fails gives an empty set, as the contract says; [TrackingLinks] has logged its own.
 */
internal class TrackedTitleMarks(
    private val links: TrackingLinks,
    private val database: BoundlessDatabase,
    private val dispatchers: DispatcherProvider,
    private val errorLog: ErrorLog,
    private val bookmarks: BookmarkedTitles? = null,
) : TitleMarks {
    override suspend fun downloaded(): Set<SeriesRef> =
        try {
            withContext(dispatchers.io) {
                database.downloadEntityQueries
                    .selectCompletedCounts { sourceId, mangaId, _ -> SeriesRef(sourceId, mangaId) }
                    .executeAsList()
                    .toSet()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            errorLog.record("Reading the downloaded titles failed. ${e.message}", LogLevel.Warning)
            emptySet()
        }

    override suspend fun bookmarked(): Set<SeriesRef> =
        try {
            bookmarks?.titles().orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            errorLog.record("Reading the starred titles failed. ${e.message}", LogLevel.Warning)
            emptySet()
        }

    override suspend fun tracked(): Set<SeriesRef> =
        when (val read = links.linkedTitles()) {
            is Outcome.Success -> read.value
            is Outcome.Failure -> emptySet()
        }
}
