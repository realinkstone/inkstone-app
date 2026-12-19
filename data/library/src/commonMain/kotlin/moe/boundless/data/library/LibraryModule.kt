package moe.boundless.data.library

import moe.boundless.data.library.backup.history.TrackedTitleMarks
import moe.boundless.data.library.sync.LibrarySyncStore
import moe.boundless.data.library.sync.SqlLibrarySyncStore
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Wires the library. It needs the `BoundlessDatabase` of `databaseModule`, and the `DispatcherProvider` and `Clock` of
 * `commonModule`. One internal module per area, each in a file of its own and filled by the task that owns the area (design
 * section 17), so no two tasks edit one wiring file: the read marks are bound, the rest are empty until their task.
 */
public val libraryModule: Module =
    module {
        includes(
            readMarksModule,
            libraryEntriesModule,
            libraryPagesModule,
            categoriesModule,
            readingHistoryModule,
            libraryUpdateStatusModule,
            libraryBackupModule,
            historyBackupModule,
            upcomingReleasesModule,
        )
        single<LibrarySyncStore> { SqlLibrarySyncStore(database = get(), dispatchers = get(), errorLog = get()) }
        single<TitleMarks> {
            TrackedTitleMarks(
                bookmarks = getOrNull(),
                links = get(),
                database = get(),
                dispatchers = get(),
                errorLog = get(),
            )
        }
        single<IncognitoSession> { MemoryIncognitoSession() }
        single<OpenReaderSafety> { MemoryOpenReaderSafety() }
    }
