package moe.boundless.feature.browse

import moe.boundless.feature.browse.catalog.CatalogueGridViewModel
import moe.boundless.feature.browse.catalog.MergedCatalogueViewModel
import moe.boundless.feature.browse.shelves.SourceShelvesViewModel
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * The source id is the one parameter of the source screen: `parametersOf(sourceId)`. The catalogue grid takes
 * `parametersOf(CatalogueGridRequest)`.
 */
public val browseFeatureModule: Module =
    module {
        factory { BrowseHomeViewModel(get(), get(), get(), get(), getOrNull()) }
        factory { SourceShelvesViewModel(get(), get(), get(), get(), getOrNull()) }
        factory { MergedCatalogueViewModel(get(), get(), get(), get(), get(), get(), get()) }
        factory { params -> CatalogueGridViewModel(params.get(), get(), get(), get(), get(), get()) }
        factory { params ->
            SourceBrowseViewModel(params.get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), getOrNull())
        }
    }
