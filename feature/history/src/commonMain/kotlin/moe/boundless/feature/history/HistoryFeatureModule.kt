package moe.boundless.feature.history

import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * The state holder of the History tab. The calendar days it groups by are read in the device's zone at the time of each build.
 */
public val historyFeatureModule: Module =
    module {
        factory {
            HistoryViewModel(
                history = get(),
                readMarks = get(),
                library = get(),
                preferences = get(),
                libraryContent = get(),
                content = get(),
                installed = get(),
                runtime = get(),
                titleMarks = get(),
                tracer = get(),
                dispatchers = get(),
                clock = get(),
                titleOverrides = getOrNull(),
                customCovers = getOrNull(),
                network = getOrNull(),
            )
        }
    }
