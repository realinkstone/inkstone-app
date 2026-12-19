package moe.boundless.data.library

import moe.boundless.data.library.sql.SqlReadMarks
import org.koin.core.module.Module
import org.koin.dsl.module

internal val readMarksModule: Module =
    module {
        single<ReadMarks> { SqlReadMarks(database = get(), dispatchers = get(), clock = get()) }
    }
