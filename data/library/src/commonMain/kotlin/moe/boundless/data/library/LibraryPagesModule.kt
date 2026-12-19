package moe.boundless.data.library

import moe.boundless.data.library.pages.SqlLibraryPages
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Binds `LibraryPages` over the saved titles table. It needs the SQLite driver and the database built over it, the
 * dispatchers, the error log and the facts the Downloaded and Tracked chips read, which `libraryModule` binds.
 */
internal val libraryPagesModule: Module =
    module {
        single<LibraryPages> {
            SqlLibraryPages(driver = get(), database = get(), dispatchers = get(), errorLog = get(), titleMarks = get())
        }
    }
