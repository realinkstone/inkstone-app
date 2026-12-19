package moe.boundless.data.library.sync

import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.data.library.entries.EntryJson
import moe.boundless.data.library.entries.StoreAccess

internal class SqlLibrarySyncStore(
    database: BoundlessDatabase,
    dispatchers: DispatcherProvider,
    errorLog: ErrorLog,
) : LibrarySyncStore {
    private val access = StoreAccess(database, dispatchers, errorLog)
    private val tombs = database.libraryTombstoneEntityQueries

    override suspend fun tombstones(): Outcome<List<LibraryTombstone>> =
        access.outcome("reading the removed titles") {
            tombs.selectAll().executeAsList().map { LibraryTombstone(SeriesRef(it.sourceId, it.mangaId), it.deletedAtEpochMillis) }
        }

    override suspend fun applyCloudUpdates(entries: List<LibraryEntry>): Outcome<Int> =
        access.outcome("applying the cloud's titles") {
            var changed = 0
            for (entry in entries) {
                tombs.applyCloud(
                    title = entry.title,
                    titleKey = entry.title.lowercase(),
                    subtitle = entry.subtitle,
                    coverUrl = entry.coverUrl,
                    imageHeadersJson = EntryJson.encodeHeaders(entry.imageHeaders),
                    genresJson = EntryJson.encodeGenres(entry.genres),
                    status = entry.status,
                    updatedAt = entry.updatedAtEpochMillis,
                    sourceId = entry.series.sourceId,
                    mangaId = entry.series.mangaId,
                )
                changed += tombs.changed().executeAsOne().toInt()
            }
            changed
        }
}
