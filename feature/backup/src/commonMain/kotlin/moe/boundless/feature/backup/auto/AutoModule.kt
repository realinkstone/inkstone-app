package moe.boundless.feature.backup.auto

import org.koin.core.module.Module
import org.koin.dsl.module

/** Binds the folder of snapshots and the runner that fills it. The platform schedulers and the launch check ask Koin for the runner. */
internal val backupAutoModule: Module =
    module {
        single { SnapshotStore(directories = get()) }
        single {
            AutoBackupRunner(
                service = get(),
                store = get(),
                schedule = get(),
                errorLog = get(),
                clock = get(),
                dispatchers = get(),
            )
        }
    }
