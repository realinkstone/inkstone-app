package moe.boundless.feature.sources.settings

import org.koin.core.module.Module
import org.koin.dsl.module

/** The source id is the one parameter: `parametersOf(sourceId)`. */
internal val sourceSettingsModule: Module =
    module {
        factory { params -> SourceSettingsViewModel(params.get(), get(), get(), get(), get(), get(), get(), get()) }
    }
