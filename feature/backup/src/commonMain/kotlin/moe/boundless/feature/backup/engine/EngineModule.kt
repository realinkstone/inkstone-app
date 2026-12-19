package moe.boundless.feature.backup.engine

import moe.boundless.data.backup.container.BackupCipher
import org.koin.core.module.Module
import org.koin.dsl.module

/** Binds the backup service over the ports of the data modules. It needs the `BackupDirectories` the platform binds. */
internal val backupEngineModule: Module =
    module {
        single<BackupService> {
            DefaultBackupService(
                exporter =
                    BackupExporter(
                        library = get(),
                        linkedSources = get(),
                        history = get(),
                        tracking = get(),
                        sources = get(),
                        novelMarks = get(),
                        blobs = get(),
                        retained = get(),
                        downloads = get(),
                        cipher = getOrNull<BackupCipher>(),
                        clock = get(),
                    ),
                opener = get(),
                restore =
                    RestoreEngine(
                        library = get(),
                        linkedSources = get(),
                        history = get(),
                        tracking = get(),
                        sources = get(),
                        novelMarks = get(),
                        blobs = get(),
                        retained = get(),
                        installed = get(),
                        downloads = get(),
                        downloadQueue = get(),
                        titles = get(),
                        errorLog = get(),
                        dispatchers = get(),
                    ),
                directories = get(),
                dispatchers = get(),
            )
        }
    }
