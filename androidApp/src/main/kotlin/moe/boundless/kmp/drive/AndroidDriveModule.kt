package moe.boundless.kmp.drive

import android.content.Context
import moe.boundless.feature.backup.drive.DriveStore
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

/** The Google Drive store of Android, listed after the backup feature so it replaces the one with no Drive. */
internal val androidDriveModule: Module =
    module {
        single<DriveStore> { GoogleDriveStore(androidContext() as Context) }
    }
