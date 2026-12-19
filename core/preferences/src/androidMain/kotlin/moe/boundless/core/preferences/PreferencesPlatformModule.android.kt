package moe.boundless.core.preferences

import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

public actual val preferencesPlatformModule: Module =
    module {
        single(PreferencesDirectory) { androidContext().filesDir.absolutePath }
        single(SynopsisExpandsByDefault) { false }
    }
