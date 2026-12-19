package moe.boundless.data.library

import moe.boundless.data.library.backup.history.HistoryBackup
import moe.boundless.data.library.backup.history.SqlHistoryBackup
import moe.boundless.data.library.backup.history.SqlTrackingLinks
import moe.boundless.data.library.backup.history.TrackingLinks
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Binds `HistoryBackup` and `TrackingLinks` over the history, bank, read mark, imported number and link tables. They need the
 * database, the dispatchers, the error log and the clock of the common module.
 */
internal val historyBackupModule: Module =
    module {
        single<HistoryBackup> { SqlHistoryBackup(database = get(), dispatchers = get(), errorLog = get()) }
        single<TrackingLinks> { SqlTrackingLinks(database = get(), dispatchers = get(), errorLog = get(), clock = get()) }
    }
