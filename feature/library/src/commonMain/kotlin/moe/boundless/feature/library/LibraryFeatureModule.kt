package moe.boundless.feature.library

import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * The library screens, the Library Updates page and the update check. One internal module per area, each in a file of its own and filled by the task
 * that owns the area (design section 17), so no two tasks edit one wiring file. `CategoryAssignViewModel` takes the titles
 * it files as its one parameter: `parametersOf(listOfSeriesRefs)`.
 */
public val libraryFeatureModule: Module =
    module {
        includes(libraryScreensModule, libraryUpdateModule)
    }
