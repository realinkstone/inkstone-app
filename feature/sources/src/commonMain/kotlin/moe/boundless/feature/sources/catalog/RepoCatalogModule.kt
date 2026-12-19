package moe.boundless.feature.sources.catalog

import org.koin.core.module.Module
import org.koin.dsl.module

/** The repository address is the one parameter: `parametersOf(repoUrl)`. */
internal val repoCatalogModule: Module =
    module {
        factory { params -> RepoCatalogViewModel(params.get(), get(), get(), get(), get(), get(), get(), get()) }
    }
