package moe.boundless.feature.backup.icloud

import moe.boundless.feature.backup.BackupDirectories
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Binds the iCloud sync service, its auto sync and the page. The container is the platform's: Apple binds the real one after this
 * module, and every other platform keeps the one with no iCloud, so the page there says iCloud is not available.
 */
internal val iCloudModule: Module =
    module {
        single<ICloudContainer> { NoICloudContainer }
        single {
            ICloudSyncService(
                backup = get(),
                container = get(),
                preferences = get(),
                workDir = get<BackupDirectories>().cache,
                clock = get(),
                errorLog = get(),
                dispatchers = get(),
            )
        }
        // The platform tells this what the device is called and is; the default suits a platform with no iCloud.
        single { ICloudDeviceIdentity() }
        single {
            ICloudDevices(
                container = get(),
                preferences = get(),
                history = get(),
                identity = get(),
                workDir = get<BackupDirectories>().cache,
                clock = get(),
                errorLog = get(),
                dispatchers = get(),
            )
        }
        single { ICloudAutoSync(get(), get(), get(), get(), get(), get(), get(), get(), get()) }
        factory { ICloudSyncViewModel(get(), get(), get(), get(), get(), get()) }
    }
