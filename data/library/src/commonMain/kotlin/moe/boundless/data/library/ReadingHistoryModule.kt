package moe.boundless.data.library

import moe.boundless.data.library.history.SqlReadingHistory
import org.koin.core.module.Module
import org.koin.dsl.binds
import org.koin.dsl.module

/**
 * Binds `ReadingHistory` and `ReadingRecorder` to one object over the history and bank tables, because the two sides share the
 * rows. It needs the database, the dispatchers, the clock and the error log of the common module, and the `IncognitoSession`.
 */
internal val readingHistoryModule: Module =
    module {
        single {
            SqlReadingHistory(database = get(), dispatchers = get(), errorLog = get(), clock = get(), incognito = get())
        } binds arrayOf(ReadingHistory::class, ReadingRecorder::class)
        // The account module replaces this with the server's streak.
        single<AccountStreakSource> { NoAccountStreak }
    }
