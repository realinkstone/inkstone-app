package moe.boundless.data.library

import moe.boundless.data.library.entries.SqlCategoryRepository
import org.koin.core.module.Module
import org.koin.dsl.module

/** Binds `CategoryRepository` over the shelves and their memberships. It needs the same four things as the saved titles. */
internal val categoriesModule: Module =
    module {
        single<CategoryRepository> { SqlCategoryRepository(database = get(), dispatchers = get(), errorLog = get(), clock = get()) }
    }
