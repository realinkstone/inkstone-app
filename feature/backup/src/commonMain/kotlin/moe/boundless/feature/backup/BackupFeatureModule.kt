package moe.boundless.feature.backup

import moe.boundless.feature.backup.auto.backupAutoModule
import moe.boundless.feature.backup.drive.driveModule
import moe.boundless.feature.backup.engine.backupEngineModule
import moe.boundless.feature.backup.flutter.flutterImportModule
import moe.boundless.feature.backup.icloud.iCloudModule
import moe.boundless.feature.backup.screen.backupScreensModule
import org.koin.core.module.Module
import org.koin.dsl.module

/** Wires the backup feature. It needs a `BackupDirectories` bound by the platform module. Listed by the composition roots. */
public val backupFeatureModule: Module =
    module {
        includes(backupEngineModule, backupAutoModule, backupScreensModule, iCloudModule, driveModule, flutterImportModule)
    }
