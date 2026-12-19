package moe.boundless.feature.backup.flutter

import moe.boundless.core.preferences.AppearancePreferences
import moe.boundless.data.backup.importers.flutter.FlutterAppData
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Binds the import of the Flutter version's data. A platform that can hold that data binds a [FlutterAppData]; without one the import
 * finds nothing and never runs.
 */
internal val flutterImportModule: Module =
    module {
        single {
            val appearance: AppearancePreferences = get()
            FlutterDataImport(
                getOrNull<FlutterAppData>(),
                get(),
                get(),
                get(),
                get(),
                get(),
                get(),
                onUpgrade = { appearance.completeOnboarding() },
            )
        }
    }
