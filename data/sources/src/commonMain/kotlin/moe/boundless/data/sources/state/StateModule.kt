package moe.boundless.data.sources.state

import moe.boundless.data.sources.runtime.BuiltInSources
import moe.boundless.data.sources.runtime.CompositeBuiltInSources
import org.koin.core.module.Module
import org.koin.dsl.binds
import org.koin.dsl.module
import kotlin.reflect.KClass

/**
 * Wiring for the installed source, settings and state stores. The store is one instance behind both its read side
 * (`InstalledSourceRepository`, which screens use) and its write side (`InstalledSourceStore`, which the installer uses).
 * It needs the `BoundlessDatabase` of `core/database`, the `SecretStore` of `core/security`, and the `DispatcherProvider`,
 * `ErrorLog` and `Clock` of `core/common`.
 */
internal val sourceStateModule: Module =
    module {
        single { SqlInstalledSourceStore(database = get(), dispatchers = get(), clock = get()) } binds
            arrayOf<KClass<*>>(InstalledSourceStore::class)
        // The read side adds the built in sources (Local Files) when the app binds any.
        single<InstalledSourceRepository> {
            val store = get<SqlInstalledSourceStore>()
            val builtIn = getOrNull<BuiltInSources>()
            if (builtIn == null ||
                (builtIn is CompositeBuiltInSources && builtIn.isEmpty)
            ) {
                store
            } else {
                BuiltInAwareRepository(store, builtIn)
            }
        }
        single<SourceSettingsRepository> {
            SqlSourceSettingsRepository(
                database = get(),
                secrets = get(),
                installed = get<InstalledSourceRepository>(),
                dispatchers = get(),
                errorLog = get(),
            )
        }
        single<SourceStateStore> { SecretSourceStateStore(secrets = get(), errorLog = get()) }
    }
