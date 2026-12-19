package moe.boundless.kmp.backup

import moe.boundless.data.backup.container.BackupCipher
import moe.boundless.data.backup.container.JcaBackupCipher
import moe.boundless.data.backup.importers.flutter.FlutterAppData
import moe.boundless.feature.backup.BackupDirectories
import okio.Path.Companion.toPath
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

/** The Android seams of the backup feature: the JCA cipher, the cache for files in flight and the folder of automatic backups. */
internal val androidBackupModule: Module =
    module {
        single<BackupCipher> { JcaBackupCipher() }
        // The Flutter version of the app used this id, so its stores are in this app's own storage when this app replaced it.
        single<FlutterAppData> { AndroidFlutterAppData(androidContext()) }
        single {
            val context = androidContext()
            BackupDirectories(
                cache = context.cacheDir.absolutePath.toPath(),
                snapshots = (context.filesDir.absolutePath + "/AutoBackups").toPath(),
            )
        }
    }
