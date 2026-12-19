package moe.boundless.feature.search

import moe.boundless.data.sources.catalog.SearchNameLookup
import moe.boundless.feature.search.fanout.CatalogSearchNames
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * The state holder of the Search tab. It needs the source runtime and its rate lanes, the installed sources, the content rules,
 * the search and Library preferences, the search history, the Library pages, the incognito switch, the response cache and the
 * common bindings, which the data layer, the preferences and the roots give it.
 */
public val searchFeatureModule: Module =
    module {
        factory {
            SearchViewModel(
                runtime = get(),
                lanes = get(),
                installed = get(),
                content = get(),
                libraryContent = get(),
                markFeed = get(),
                preferences = get(),
                history = get(),
                libraryPages = get(),
                incognito = get(),
                responseCache = get(),
                tracer = get(),
                clock = get(),
                dispatchers = get(),
                handoff = get(),
                catalog = getOrNull(),
                names = getOrNull<SearchNameLookup>()?.let { CatalogSearchNames(it) },
            )
        }
    }
