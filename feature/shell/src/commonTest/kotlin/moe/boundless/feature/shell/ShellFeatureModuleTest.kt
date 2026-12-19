package moe.boundless.feature.shell

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.common.SearchHandoff
import moe.boundless.core.common.commonModule
import moe.boundless.core.preferences.LibraryContentPreferences
import moe.boundless.core.preferences.NavLayoutPreferences
import moe.boundless.core.preferences.SidebarPreferences
import moe.boundless.core.tracing.NoTracer
import moe.boundless.core.tracing.Tracer
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.library.IncognitoSession
import moe.boundless.data.library.LibraryPages
import moe.boundless.data.library.ReadMarks
import moe.boundless.data.library.ReadingHistory
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeIncognitoSession
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeLibraryContentPreferences
import moe.boundless.data.testing.FakeNavLayoutPreferences
import moe.boundless.data.testing.FakeReadMarks
import moe.boundless.data.testing.FakeReadingHistory
import moe.boundless.data.testing.FakeSidebarPreferences
import moe.boundless.data.testing.FakeSourceRuntime
import org.koin.core.parameter.parametersOf
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

/** The module resolves from a graph that holds the stores, the data layer and the common bindings, which is what the app roots give it. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShellFeatureModuleTest {
    private fun graph() =
        koinApplication {
            modules(
                commonModule,
                module {
                    single<NavLayoutPreferences> { FakeNavLayoutPreferences() }
                    single<SidebarPreferences> { FakeSidebarPreferences() }
                    single<Tracer> { NoTracer }
                    single { SearchHandoff() }
                    single<IncognitoSession> { FakeIncognitoSession() }
                    single<ReadingHistory> { FakeReadingHistory(incognito = get()) }
                    single<ReadMarks> { FakeReadMarks() }
                    single<LibraryPages> { FakeLibrary() }
                    single<ContentAccess> { FakeContentAccess() }
                    single<LibraryContentPreferences> { FakeLibraryContentPreferences() }
                    single<InstalledSourceRepository> { FakeInstalledSourceRepository() }
                    single<SourceRuntime> { FakeSourceRuntime() }
                },
                shellFeatureModule,
            )
        }.koin

    @Test
    fun `the two mailboxes are one object each`() {
        val koin = graph()

        assertSame(koin.get<TabSwitchRequests>(), koin.get<TabSwitchRequests>())
        assertSame(koin.get<AppLinkRequests>(), koin.get<AppLinkRequests>())
    }

    @Test
    fun `the shell resolves with and without the Mac parameter`() =
        runShellTest {
            val koin = graph()

            val phone = koin.get<ShellViewModel>()
            val mac = koin.get<ShellViewModel> { parametersOf(true) }

            assertNotSame(phone, mac)
        }

    @Test
    fun `the navigation page resolves`() {
        graph().get<NavigationSettingsViewModel>()
    }

    @Test
    fun `the first loaded state ends the span the holder began`() =
        runShellTest {
            val shell = ShellFixture()
            assertEquals(emptyList(), shell.tracer.events)

            shell.viewModel
            assertEquals(listOf("begin screen.shell.load"), shell.tracer.events)

            advanceUntilIdle()
            assertEquals(listOf("begin screen.shell.load", "end screen.shell.load"), shell.tracer.events)
        }

    @Test
    fun `a later change of the layout opens no second span`() =
        runShellTest {
            val shell = started(ShellFixture())

            shell.layout.update { it.copy(confirmExit = true) }
            shell.sidebar.markSummonLearned()
            advanceUntilIdle()

            assertEquals(listOf("begin screen.shell.load", "end screen.shell.load"), shell.tracer.events)
        }

    @Test
    fun `a holder cleared before it loaded still ends its span`() =
        runShellTest {
            val shell = ShellFixture()
            shell.viewModel

            shell.leave()
            advanceUntilIdle()

            assertEquals(listOf("begin screen.shell.load", "end screen.shell.load"), shell.tracer.events)
        }
}
