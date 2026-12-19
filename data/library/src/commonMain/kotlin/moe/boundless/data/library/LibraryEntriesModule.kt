package moe.boundless.data.library

import moe.boundless.data.library.entries.SqlDuplicateMerger
import moe.boundless.data.library.entries.SqlLibraryMigration
import moe.boundless.data.library.entries.SqlLibraryRepository
import moe.boundless.data.library.entries.SqlLinkedSources
import moe.boundless.data.library.entries.SqlTrackerScores
import moe.boundless.data.library.entries.SqlTrackerStatuses
import moe.boundless.data.library.entries.StoreAccess
import org.koin.core.module.Module
import org.koin.dsl.module

/** Binds `LibraryRepository` and `LibraryMigration` over the saved titles table. It needs the database, the dispatchers, the clock and the error log. */
internal val libraryEntriesModule: Module =
    module {
        single<TrackerScores> { SqlTrackerScores(StoreAccess(database = get(), dispatchers = get(), errorLog = get())) }
        single<TrackerStatuses> { SqlTrackerStatuses(StoreAccess(database = get(), dispatchers = get(), errorLog = get())) }
        single<LibraryMigration> { SqlLibraryMigration(database = get(), dispatchers = get(), errorLog = get(), clock = get()) }
        single<LinkedSources> { SqlLinkedSources(database = get(), dispatchers = get(), errorLog = get()) }
        single<DuplicateMerger> { SqlDuplicateMerger(database = get(), dispatchers = get(), errorLog = get(), clock = get()) }
        single<LibraryRepository> { SqlLibraryRepository(database = get(), dispatchers = get(), errorLog = get(), clock = get()) }
    }
