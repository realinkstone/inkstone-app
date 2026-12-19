package moe.boundless.feature.library.update

import moe.boundless.core.common.commonModule
import moe.boundless.core.preferences.LibraryContentPreferences
import moe.boundless.core.preferences.LibraryUpdatePreferences
import moe.boundless.core.tracing.tracingModule
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.library.CategoryRepository
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.LibraryUpdateRunner
import moe.boundless.data.library.LibraryUpdateStatusStore
import moe.boundless.data.sources.http.RateLaneStatuses
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeLibraryContentPreferences
import moe.boundless.data.testing.FakeLibraryUpdatePreferences
import moe.boundless.data.testing.FakeLibraryUpdateStatusStore
import moe.boundless.data.testing.FakeRateLaneStatuses
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.feature.library.LIBRARY_UPDATE_LANES_PROPERTY
import moe.boundless.feature.library.LibraryUpdatesViewModel
import moe.boundless.feature.library.libraryFeatureModule
import moe.boundless.feature.library.libraryUpdateModule
import org.koin.core.Koin
import org.koin.core.module.Module
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertSame

/**
 * The module resolves from a graph that holds the data layer, the preferences and the common bindings, which the app roots give
 * it. A module value is shared by every graph made from it and keeps its single instances until the graph is closed, so each
 * test closes its own.
 */
class LibraryUpdateModuleTest {
    private val everythingTheRunnerNeeds: Module =
        module {
            val library = FakeLibrary()
            single<LibraryRepository> { library }
            single<CategoryRepository> { library }
            single<InstalledSourceRepository> { FakeInstalledSourceRepository() }
            single<SourceRuntime> { FakeSourceRuntime() }
            single<RateLaneStatuses> { FakeRateLaneStatuses() }
            single<LibraryUpdatePreferences> { FakeLibraryUpdatePreferences() }
            single<ContentAccess> { FakeContentAccess() }
            single<LibraryContentPreferences> { FakeLibraryContentPreferences() }
            single<LibraryUpdateStatusStore> { FakeLibraryUpdateStatusStore() }
        }

    private fun withGraph(
        lanes: String? = null,
        feature: Module = libraryUpdateModule,
        block: Koin.() -> Unit,
    ) {
        val app =
            koinApplication {
                if (lanes != null) properties(mapOf(LIBRARY_UPDATE_LANES_PROPERTY to lanes))
                modules(commonModule, tracingModule, everythingTheRunnerNeeds, feature)
            }
        try {
            app.koin.block()
        } finally {
            app.close()
        }
    }

    private fun Koin.limits(): UpdateLimits = assertIs<DefaultLibraryUpdateRunner>(get<LibraryUpdateRunner>()).limits

    @Test
    fun `the contract is bound to the real runner`() = withGraph { assertIs<DefaultLibraryUpdateRunner>(get<LibraryUpdateRunner>()) }

    @Test
    fun `the runner is one object for the whole app`() = withGraph { assertSame(get<LibraryUpdateRunner>(), get<LibraryUpdateRunner>()) }

    @Test
    fun `without a property the check keeps four titles in flight`() =
        withGraph {
            assertEquals(UpdateLimits(global = 4, perSource = 2), limits())
        }

    @Test
    fun `the Mac sets the figure through the property`() = withGraph(lanes = "6") { assertEquals(6, limits().global) }

    @Test
    fun `a property that is not a number reads as the default`() {
        withGraph(lanes = "plenty") { assertEquals(4, limits().global) }
        withGraph(lanes = "") { assertEquals(4, limits().global) }
    }

    @Test
    fun `the page resolves and is a new holder every time`() =
        withGraph {
            assertNotSame(get<LibraryUpdatesViewModel>(), get<LibraryUpdatesViewModel>())
        }

    @Test
    fun `the feature module includes the update module`() =
        withGraph(feature = libraryFeatureModule) {
            assertIs<DefaultLibraryUpdateRunner>(get<LibraryUpdateRunner>())
        }
}
