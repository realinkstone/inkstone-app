package moe.boundless.data.library

import moe.boundless.data.library.updates.SqlLibraryUpdateStatusStore
import org.koin.core.module.Module
import org.koin.dsl.module

/** Binds `LibraryUpdateStatusStore` over the one row of the last update check. It needs the database, the dispatchers and the error log. */
internal val libraryUpdateStatusModule: Module =
    module {
        single<LibraryUpdateStatusStore> { SqlLibraryUpdateStatusStore(database = get(), dispatchers = get(), errorLog = get()) }
    }
