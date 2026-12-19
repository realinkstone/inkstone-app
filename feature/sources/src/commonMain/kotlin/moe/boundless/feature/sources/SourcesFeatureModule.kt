package moe.boundless.feature.sources

import moe.boundless.feature.sources.catalog.repoCatalogModule
import moe.boundless.feature.sources.home.sourcesHomeModule
import moe.boundless.feature.sources.settings.sourceSettingsModule
import org.koin.core.module.Module
import org.koin.dsl.module

/** Every state holder of the sources screens: the Sources home, a repository's catalog and a source's settings. */
public val sourcesFeatureModule: Module =
    module {
        includes(sourcesHomeModule, repoCatalogModule, sourceSettingsModule)
    }
