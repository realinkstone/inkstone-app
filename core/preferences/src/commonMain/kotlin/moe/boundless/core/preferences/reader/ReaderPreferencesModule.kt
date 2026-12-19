package moe.boundless.core.preferences.reader

import org.koin.core.module.Module
import org.koin.dsl.module

/** Binds [ReaderPreferences] over the app's DataStore (bound by `preferencesModule`). Listed by the composition roots. */
public val readerPreferencesModule: Module =
    module {
        single<ReaderPreferences> { DataStoreReaderPreferences(get()) }
    }
