package moe.boundless.feature.browse.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.SourceMedium
import moe.boundless.data.sources.catalog.CatalogFeed
import moe.boundless.data.sources.catalog.WantedName
import moe.boundless.data.testing.FakeCatalogStore
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private inline fun <reified VM : ViewModel> ViewModelStore.hostGrid(noinline create: () -> VM): VM {
    val factory = viewModelFactory { addInitializer(VM::class) { create() } }
    return ViewModelProvider.create(this, factory)[VM::class]
}

@OptIn(ExperimentalCoroutinesApi::class)
class CatalogueGridViewModelTest {
    private class Rig(
        scope: TestScope,
        val store: FakeCatalogStore,
    ) {
        val dispatcher = StandardTestDispatcher(scope.testScheduler)
        val identity = RecordingIdentity(store)
        private val vms = ViewModelStore()
        val viewModel: CatalogueGridViewModel =
            vms.hostGrid {
                CatalogueGridViewModel(
                    CatalogueGridRequest(CatalogOrder.Name, ""),
                    store,
                    FakeInstalledSourceRepository(listOf(testInstalled("a"), testInstalled("b"))),
                    FakeContentAccess(ContentRules()),
                    identity,
                    object : DispatcherProvider {
                        override val io = dispatcher
                        override val default = dispatcher
                        override val main = dispatcher
                    },
                )
            }
        val state: CatalogueGridUiState get() = viewModel.state.value

        fun settle() = dispatcher.scheduler.advanceUntilIdle()
    }

    private fun run(
        setup: suspend (FakeCatalogStore) -> Unit,
        block: suspend Rig.() -> Unit,
    ) {
        val main = StandardTestDispatcher()
        Dispatchers.setMain(main)
        try {
            runTest(main) {
                val store = FakeCatalogStore()
                setup(store)
                val rig = Rig(this, store)
                rig.settle()
                rig.block()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    private suspend fun FakeCatalogStore.keep(
        id: String,
        titles: List<String>,
    ) {
        record(id, titles.mapIndexed { i, t -> testManga("$id$i", t) }, SourceMedium.Comics, CatalogFeed.Latest, firstPage = true)
    }

    @Test
    fun `the grid asks the title databases about the titles it shows`() =
        run(setup = { it.keep("a", listOf("Omniscient Reader", "Solo Leveling")) }) {
            assertEquals(setOf(WantedName("Omniscient Reader", false), WantedName("Solo Leveling", false)), identity.wanted.toSet())
        }

    @Test
    fun `a merge shows in the grid in place`() =
        run(
            setup = {
                it.keep("a", listOf("Alpha Work", "Omniscient Reader", "Zeta Work"))
                it.keep("b", listOf("Omniscient Reader's Viewpoint"))
            },
        ) {
            assertEquals(4, state.cards.size)
            assertEquals(4, state.total)

            identity.learn("omniscientreader", "omniscientreadersviewpoint")
            settle()

            assertEquals(3, state.cards.size)
            assertEquals(3, state.total)
            val joined = state.cards.first { it.sourceCount == 2 }
            assertTrue(joined.title.startsWith("Omniscient Reader"))
            assertEquals(listOf("Alpha Work", joined.title, "Zeta Work"), state.cards.map { it.title })
        }

    @Test
    fun `a merge in the grid leaves the loaded pages and the end alone`() =
        run(
            setup = {
                it.keep("a", (1..40).map { n -> "Series Number ${n.toString().padStart(2, '0')}" } + "Omniscient Reader")
                it.keep("b", listOf("Omniscient Reader's Viewpoint"))
            },
        ) {
            viewModel.onEvent(CatalogueGridEvent.LoadMore)
            settle()
            val loaded = state.cards.size

            identity.learn("omniscientreader", "omniscientreadersviewpoint")
            settle()

            assertEquals(loaded - 1, state.cards.size, "one card fewer, nothing reset to the first page")
            assertTrue(state.isLoaded)
        }
}
