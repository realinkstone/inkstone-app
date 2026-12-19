package moe.boundless.data.backup.open

import moe.boundless.data.backup.container.BackupCipher
import moe.boundless.data.backup.importers.ForeignImporter
import org.koin.core.module.Module
import org.koin.dsl.module

// The cipher is the platform's; a build that binds none can still open files that are not encrypted.
internal val openModule: Module =
    module {
        single { BackupOpener(importers = getAll<ForeignImporter>(), cipher = getOrNull<BackupCipher>()) }
    }
