package moe.boundless.feature.backup.drive

import moe.boundless.data.local.LocalPack
import moe.boundless.feature.backup.BackupDirectories
import org.koin.core.module.Module
import org.koin.dsl.module

/** Binds the Google Drive backup. The store is the platform's: Apple binds the real one after this module, the rest keep none. */
internal val driveModule: Module =
    module {
        single<DriveStore> { NoDriveStore }
        single {
            val pack = getOrNull<LocalPack>()
            DriveBackupService(
                backup = get(),
                store = get(),
                workDir = get<BackupDirectories>().cache,
                clock = get(),
                errorLog = get(),
                localFiles =
                    pack?.let {
                        DriveLocalFiles(it, get(), get<BackupDirectories>().cache, get())
                    },
            )
        }
        single { DriveAutoBackup(get(), get(), get(), get(), get()) }
        factory { DriveBackupViewModel(get(), get(), getOrNull()) }
    }
