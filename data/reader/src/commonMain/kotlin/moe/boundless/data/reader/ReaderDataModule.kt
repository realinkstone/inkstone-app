package moe.boundless.data.reader

import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Wires the reader's storage. It needs the `BoundlessDatabase` of `databaseModule`, and the `DispatcherProvider` and `Clock` of
 * `commonModule`. Listed by the composition roots.
 */
public val readerDataModule: Module =
    module {
        includes(novelMarksBackupModule)
        single<NovelMarks> { SqlNovelMarks(database = get(), dispatchers = get(), clock = get()) }
    }
