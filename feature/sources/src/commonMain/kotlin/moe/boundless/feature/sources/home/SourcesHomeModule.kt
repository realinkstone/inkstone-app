package moe.boundless.feature.sources.home

import org.koin.core.module.Module
import org.koin.dsl.module

internal val sourcesHomeModule: Module =
    module {
        factory { SourcesHomeViewModel(get(), get(), get(), get(), get(), get()) }
    }
