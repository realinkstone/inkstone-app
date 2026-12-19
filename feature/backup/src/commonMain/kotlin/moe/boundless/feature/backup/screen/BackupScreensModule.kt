package moe.boundless.feature.backup.screen

import org.koin.core.module.Module
import org.koin.dsl.module

/** The Backup page's holder. */
internal val backupScreensModule: Module =
    module {
        factory {
            BackupViewModel(
                service = get(),
                runner = get(),
                store = get(),
                schedule = get(),
                directories = get(),
                dispatchers = get(),
                clock = get(),
            )
        }
    }
