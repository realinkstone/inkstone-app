package moe.boundless.data.reader

import moe.boundless.data.reader.backup.NovelMarksBackup
import moe.boundless.data.reader.backup.SqlNovelMarksBackup
import org.koin.core.module.Module
import org.koin.dsl.module

/** Binds `NovelMarksBackup` over the novel mark table. It needs the database, the dispatchers and the error log of the common module. */
internal val novelMarksBackupModule: Module =
    module {
        single<NovelMarksBackup> { SqlNovelMarksBackup(database = get(), dispatchers = get(), errorLog = get()) }
    }
