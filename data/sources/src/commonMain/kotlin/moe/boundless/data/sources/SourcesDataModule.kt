package moe.boundless.data.sources

import moe.boundless.data.sources.catalog.catalogModule
import moe.boundless.data.sources.descramble.descrambleModule
import moe.boundless.data.sources.engine.engineModule
import moe.boundless.data.sources.engine.policy.installedHostPolicyModule
import moe.boundless.data.sources.http.sourceHttpModule
import moe.boundless.data.sources.images.imagesDataModule
import moe.boundless.data.sources.install.installModule
import moe.boundless.data.sources.runtime.builtInSourcesModule
import moe.boundless.data.sources.runtime.runtimeModule
import moe.boundless.data.sources.state.sourceStateModule
import moe.boundless.data.sources.webview.webViewModule
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Everything the source layer binds: the HTTP client, challenge sessions, stores, installer, engine, host policy, runtime,
 * the image request resolver and descramble gateway, and the catalog and saved repository contracts. An app lists it after
 * the core modules it needs.
 */
public val sourcesDataModule: Module =
    module {
        includes(
            sourceHttpModule,
            webViewModule,
            builtInSourcesModule,
            sourceStateModule,
            installModule,
            descrambleModule,
            engineModule,
            installedHostPolicyModule,
            runtimeModule,
            imagesDataModule,
            sourcesBackupModule,
            catalogModule,
        )
        single<SourceCatalogRepository> { DefaultSourceCatalogRepository(get()) }
        single<SavedRepoRepository> { SqlDelightSavedRepoRepository(get(), get()) }
    }
