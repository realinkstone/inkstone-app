package moe.boundless.core.preferences

import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * The preferences of a JVM app that keeps them in [directory], one file per blob, instead of the temporary folder the JVM platform
 * module uses for tests. Bound after [preferencesPlatformModule] so it replaces that binding.
 */
public fun filePreferencesModule(
    directory: String,
    synopsisExpandsByDefault: Boolean = false,
): Module =
    module {
        single(PreferencesDirectory) { directory }
        single(SynopsisExpandsByDefault) { synopsisExpandsByDefault }
    }
