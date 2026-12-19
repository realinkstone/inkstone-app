package moe.boundless.data.library

import moe.boundless.data.library.backup.library.LibraryBackup
import moe.boundless.data.library.backup.library.SqlLibraryBackup
import org.koin.core.module.Module
import org.koin.dsl.module

/** Binds `LibraryBackup` over the library tables. It needs the database, the dispatchers, the error log and the clock. */
internal val libraryBackupModule: Module =
    module {
        single<LibraryBackup> { SqlLibraryBackup(database = get(), dispatchers = get(), errorLog = get(), clock = get()) }
    }
