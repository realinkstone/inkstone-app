package moe.boundless.core.preferences

import org.koin.core.module.Module
import org.koin.dsl.module
import java.nio.file.Files

public actual val preferencesPlatformModule: Module =
    module {
        single(PreferencesDirectory) { Files.createTempDirectory("boundless-prefs").toString() }
        single(SynopsisExpandsByDefault) { false }
    }
