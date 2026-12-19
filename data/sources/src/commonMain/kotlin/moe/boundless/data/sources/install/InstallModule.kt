package moe.boundless.data.sources.install

import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Wiring for the installer. It needs the `HttpTransport` of `core/network`, the `SourceCatalogRepository` bound beside
 * this module, the stores of the state module, and the `SourceRuntime` of the runtime module. The gate reads the
 * `ContentPreferences` of `preferencesModule`, as does the launch sweep with its `AppPreferences`.
 */
internal val installModule: Module =
    module {
        single<RestrictedContentGate> { PreferenceRestrictedContentGate(get()) }
        single<SourceInstaller> {
            DefaultSourceInstaller(
                store = get(),
                settings = get(),
                state = get(),
                downloader = SourceDownloader(transport = get()),
                catalog = get(),
                runtime = get(),
                gate = get(),
                errorLog = get(),
            )
        }
        single { LaunchUpdateSweep(preferences = get(), installer = get()) }
        single<LaunchReports> { get<LaunchUpdateSweep>() }
    }
