package moe.boundless.feature.settings.appearance

import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.preferences.AppearancePreferences
import moe.boundless.data.testing.FakeAppearancePreferences
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.feature.settings.runSettingsScreenTest
import moe.boundless.feature.settings.settingsFeatureModule
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertNotSame
import kotlin.test.assertSame

class AppearanceModuleTest {
    @Test
    fun `the whole app shares one service and one hub and each page gets its own state holder`() =
        runSettingsScreenTest { dispatcher ->
            val app =
                koinApplication {
                    modules(
                        settingsFeatureModule,
                        module {
                            single<AppearancePreferences> { FakeAppearancePreferences() }
                            single<DispatcherProvider> { TestDispatcherProvider(dispatcher) }
                            single<ErrorLog> { NoErrorLog }
                        },
                    )
                }
            try {
                val koin = app.koin
                assertSame(koin.get<LookService>(), koin.get<LookService>())
                assertSame(koin.get<LookEnvironmentHub>(), koin.get<LookEnvironmentHub>())
                assertNotSame(koin.get<AppearanceViewModel>(), koin.get<AppearanceViewModel>())
            } finally {
                app.close()
            }
        }
}
