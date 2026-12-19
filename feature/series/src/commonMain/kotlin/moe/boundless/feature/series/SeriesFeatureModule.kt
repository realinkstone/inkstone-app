package moe.boundless.feature.series

import moe.boundless.data.comments.commentsDataModule
import moe.boundless.data.metadata.metadataDataModule
import moe.boundless.data.sources.catalog.CatalogNameLookup
import moe.boundless.data.sources.catalog.SearchNameLookup
import moe.boundless.feature.series.comments.CommentsViewModel
import moe.boundless.feature.series.copies.SeriesCopiesViewModel
import moe.boundless.feature.series.metadata.MetadataCatalogNames
import moe.boundless.feature.series.metadata.MetadataSearchNames
import moe.boundless.feature.series.metadata.MetadataViewModel
import moe.boundless.feature.series.sources.SeriesSourcesViewModel
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * The title is the one parameter of the series page: `parametersOf(seriesRef)` with a `SeriesRef`. The comments of a title take
 * `parametersOf(commentsRequest)`, the other sources of a title `parametersOf(SeriesCopiesRequest)`. The comment room's own data is included, so a host binds one module for both.
 */
public val seriesFeatureModule: Module =
    module {
        includes(commentsDataModule, metadataDataModule)
        factory { MetadataViewModel(get()) }
        // The merged catalogue asks the title databases for alternate names through the same repository.
        single<CatalogNameLookup> { MetadataCatalogNames(get()) }
        single<SearchNameLookup> { MetadataSearchNames(get()) }
        factory { params ->
            SeriesViewModel(
                params.get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                getOrNull(),
                getOrNull(),
                getOrNull(),
                getOrNull(),
                getOrNull(),
                getOrNull(),
                getOrNull(),
                getOrNull(),
                getOrNull(),
                getOrNull(),
                getOrNull(),
                getOrNull(),
                getOrNull(),
            )
        }
        factory { params -> SeriesCopiesViewModel(params.get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
        factory { params -> SeriesSourcesViewModel(params.get(), get(), get(), get(), get()) }
        factory { params -> CommentsViewModel(params.get(), get(), get(), get(), get(), get(), getOrNull()) }
    }
