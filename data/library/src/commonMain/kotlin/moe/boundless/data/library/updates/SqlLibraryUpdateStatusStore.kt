package moe.boundless.data.library.updates

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOneOrNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.library.LibraryUpdateStatus
import moe.boundless.data.library.LibraryUpdateStatusStore
import moe.boundless.data.library.entries.StoreAccess

/**
 * [LibraryUpdateStatusStore] over `libraryUpdateStatusEntity`, a table that holds one row: recording replaces it. It lives on
 * this device only and is never part of a backup, so restoring never shows another device's last check. The figures of each
 * source sit in one text column, because the Last Check card reads them with the row and nothing queries them.
 */
internal class SqlLibraryUpdateStatusStore(
    database: BoundlessDatabase,
    dispatchers: DispatcherProvider,
    errorLog: ErrorLog,
) : LibraryUpdateStatusStore {
    private val access = StoreAccess(database, dispatchers, errorLog)
    private val queries = database.libraryUpdateStatusEntityQueries

    override val status: Flow<LibraryUpdateStatus?> =
        access.guarded(
            what = "watching the last update check",
            fallback = null,
            source =
                queries
                    .select()
                    .asFlow()
                    .mapToOneOrNull(access.io)
                    .map { it?.toStatus() }
                    .distinctUntilChanged(),
        )

    override suspend fun record(status: LibraryUpdateStatus): Outcome<Unit> =
        access.outcome("recording the update check") {
            queries.upsert(
                atEpochMillis = status.atEpochMillis,
                triggerName = status.trigger.name,
                checked = status.checked.toLong(),
                skipped = status.skipped.toLong(),
                updated = status.updated.toLong(),
                failed = status.failed.toLong(),
                skippedMissing = status.skippedMissing.toLong(),
                skippedDisabled = status.skippedDisabled.toLong(),
                skippedUnreachable = status.skippedUnreachable.toLong(),
                durationMs = status.durationMs,
                sourcesJson = StatusJson.encode(status.sources),
            )
        }
}
