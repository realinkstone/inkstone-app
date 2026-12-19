package moe.boundless.data.sources.state

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SettingsField
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.preferences.ContentPreferences
import moe.boundless.core.preferences.preferencesModule
import moe.boundless.core.security.SecretStore
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.core.testing.FakeSecretStore
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.SourceCatalogRepository
import moe.boundless.data.sources.fakes.FakeSourceRuntime
import moe.boundless.data.sources.fakes.installedSource
import moe.boundless.data.sources.install.FakeCatalog
import moe.boundless.data.sources.install.PreferenceRestrictedContentGate
import moe.boundless.data.sources.install.RestrictedContentGate
import moe.boundless.data.sources.install.SourceInstaller
import moe.boundless.data.sources.install.installModule
import moe.boundless.data.sources.runtime.SourceRuntime
import org.koin.core.Koin
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Clock

/** The state and install modules resolve every contract out of what the other modules bind. */
class StateModuleTest {
    private val secrets = FakeSecretStore()

    private fun withContainer(block: suspend (Koin) -> Unit) =
        runTest {
            val app =
                koinApplication {
                    modules(
                        module {
                            single { BoundlessDatabase(createInMemoryDriver()) }
                            single<SecretStore> { secrets }
                            single<DispatcherProvider> { ImmediateDispatchers }
                            single<ErrorLog> { InMemoryErrorLog() }
                            single<Clock> { FakeClock() }
                            single<HttpTransport> { FakeHttpTransport() }
                            single<SourceCatalogRepository> { FakeCatalog() }
                            single<SourceRuntime> { FakeSourceRuntime() }
                        },
                        preferencesModule,
                        sourceStateModule,
                        installModule,
                    )
                }
            try {
                block(app.koin)
            } finally {
                app.close()
            }
        }

    @Test
    fun `the installed source store is one instance behind its read and write sides`() =
        withContainer { koin ->
            assertIs<SqlInstalledSourceStore>(koin.get<InstalledSourceStore>())
            assertSame(koin.get<InstalledSourceStore>(), koin.get<InstalledSourceRepository>())
        }

    @Test
    fun `settings and state resolve to the real stores`() =
        withContainer { koin ->
            assertIs<SqlSourceSettingsRepository>(koin.get<SourceSettingsRepository>())
            assertIs<SecretSourceStateStore>(koin.get<SourceStateStore>())
            assertSame(koin.get<SourceStateStore>(), koin.get<SourceStateStore>())
        }

    @Test
    fun `the installer resolves and the gate reads the saved preferences`() =
        withContainer { koin ->
            assertIs<PreferenceRestrictedContentGate>(koin.get<RestrictedContentGate>())
            assertIs<SourceInstaller>(koin.get<SourceInstaller>())
        }

    @Test
    fun `the gate of the stored settings is always open in Inkstone`() =
        withContainer { koin ->
            val gate = koin.get<RestrictedContentGate>()
            assertTrue(gate.isUnlocked())

            koin.get<ContentPreferences>().setUnrestrictedUnlocked(false)

            assertTrue(gate.isUnlocked())
        }

    @Test
    fun `a secure setting written through the container reaches the secret store`() =
        withContainer { koin ->
            val installed = koin.get<InstalledSourceStore>()
            installed.upsert(
                installedSource("ext").copy(
                    settingsSchema = listOf(SettingsField.Text("password", "Password", secure = true)),
                ),
                "",
            )

            koin.get<SourceSettingsRepository>().set("ext", "password", "hunter2")

            assertEquals(listOf("hunter2"), secrets.values.values.toList())
        }
}
