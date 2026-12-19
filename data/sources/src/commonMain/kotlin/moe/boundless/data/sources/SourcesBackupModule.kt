package moe.boundless.data.sources

import moe.boundless.data.sources.backup.DefaultSourcesBackup
import moe.boundless.data.sources.backup.SourcesBackup
import org.koin.core.module.Module
import org.koin.dsl.module

/** Binds `SourcesBackup` over the saved repositories, the installed sources, the catalog and the installer. */
internal val sourcesBackupModule: Module =
    module {
        single<SourcesBackup> {
            DefaultSourcesBackup(
                savedRepos = get(),
                installedSources = get(),
                catalog = get(),
                installer = get(),
                errorLog = get(),
            )
        }
    }
