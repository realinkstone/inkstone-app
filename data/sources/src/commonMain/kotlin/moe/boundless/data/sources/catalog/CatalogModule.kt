package moe.boundless.data.sources.catalog

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.AppForeground
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.ContentRules
import moe.boundless.core.preferences.AppearancePreferences
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.sources.state.InstalledSourceRepository
import org.koin.core.module.Module
import org.koin.dsl.module

/** The merged catalogue's store and the crawl that fills it; a graph without a database gets ones that keep nothing. */
internal val catalogModule: Module =
    module {
        single<CatalogStore> {
            val database = getOrNull<BoundlessDatabase>()
            if (database == null) NoCatalogStore else SqlCatalogStore(database, get(), get(), get())
        }
        single {
            CatalogCrawler(
                store = get(),
                runtime = get(),
                installed = get<InstalledSourceRepository>().installed,
                rules = getOrNull<ContentAccess>()?.rules ?: flowOf(ContentRules()),
                wholeCatalogue =
                    getOrNull<AppearancePreferences>()?.settings?.map { it.buildWholeCatalogue }?.distinctUntilChanged() ?: flowOf(true),
                inFront = getOrNull<AppForeground>()?.isForeground ?: MutableStateFlow(true),
                lanes = get(),
                clock = get(),
                errorLog = get(),
                // One coroutine at a time: the crawl keeps its state in plain fields.
                scope = CoroutineScope(SupervisorJob() + get<DispatcherProvider>().default.limitedParallelism(1)),
            )
        }
        single<CatalogIdentity> {
            val lookup = getOrNull<CatalogNameLookup>()
            if (lookup == null || getOrNull<BoundlessDatabase>() == null) {
                NoCatalogIdentity
            } else {
                CatalogIdentityResolver(
                    store = get(),
                    lookup = lookup,
                    enabled =
                        getOrNull<AppearancePreferences>()?.settings?.map { it.catalogue.matchAltTitles }?.distinctUntilChanged()
                            ?: flowOf(true),
                    inFront = getOrNull<AppForeground>()?.isForeground ?: MutableStateFlow(true),
                    clock = get(),
                    scope = CoroutineScope(SupervisorJob() + get<DispatcherProvider>().default.limitedParallelism(1)),
                )
            }
        }
        single<CatalogCrawl> { if (getOrNull<BoundlessDatabase>() == null) NoCatalogCrawl else get<CatalogCrawler>() }
    }
