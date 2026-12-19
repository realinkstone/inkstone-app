package moe.boundless.feature.browse.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.catalog.CatalogAlias
import moe.boundless.core.model.catalog.CatalogProgress
import moe.boundless.core.model.design.CatalogueCoverSize
import moe.boundless.core.model.design.CatalogueEdgeBlur
import moe.boundless.core.model.design.CatalogueLayout
import moe.boundless.core.model.design.CatalogueRow
import moe.boundless.data.sources.catalog.CatalogFeed
import moe.boundless.data.sources.catalog.CatalogIdentity
import moe.boundless.data.sources.catalog.CatalogStore
import moe.boundless.data.sources.catalog.WantedName
import moe.boundless.data.testing.FakeAppearancePreferences
import moe.boundless.data.testing.FakeCatalogCrawl
import moe.boundless.data.testing.FakeCatalogStore
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

private inline fun <reified VM : ViewModel> ViewModelStore.host(noinline create: () -> VM): VM {
    val factory = viewModelFactory { addInitializer(VM::class) { create() } }
    return ViewModelProvider.create(this, factory)[VM::class]
}

/** A [CatalogIdentity] that writes down what was asked and joins names when a test says a database answered. */
internal class RecordingIdentity(
    private val store: CatalogStore,
) : CatalogIdentity {
    val wanted = ArrayList<WantedName>()
    private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    override val learned: Flow<Unit> = changes

    override fun want(titles: List<WantedName>) {
        wanted += titles
    }

    suspend fun learn(
        from: String,
        to: String,
        novel: Boolean = false,
    ) {
        if (store.learnAlias(CatalogAlias(from, to, "Test:1"), novel)) changes.emit(Unit)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MergedCatalogueViewModelTest {
    private class Rig(
        scope: TestScope,
        sources: List<InstalledSource>,
        rules: ContentRules,
        val store: FakeCatalogStore,
        val crawl: FakeCatalogCrawl,
    ) {
        val dispatcher = StandardTestDispatcher(scope.testScheduler)
        val installed = FakeInstalledSourceRepository(sources)
        val appearance = FakeAppearancePreferences()
        val identity = RecordingIdentity(store)
        private val vms = ViewModelStore()
        val viewModel: MergedCatalogueViewModel =
            vms.host {
                MergedCatalogueViewModel(
                    store,
                    crawl,
                    installed,
                    FakeContentAccess(rules),
                    appearance,
                    identity,
                    object : DispatcherProvider {
                        override val io = dispatcher
                        override val default = dispatcher
                        override val main = dispatcher
                    },
                )
            }

        val state: MergedCatalogueUiState get() = viewModel.state.value

        fun settle() = dispatcher.scheduler.advanceUntilIdle()

        fun advance(millis: Long) {
            dispatcher.scheduler.advanceTimeBy(millis)
            dispatcher.scheduler.runCurrent()
        }

        fun send(event: MergedCatalogueEvent) {
            viewModel.onEvent(event)
            settle()
        }
    }

    // What the crawl would have kept: a source's latest feed and lead feed first pages.
    private suspend fun FakeCatalogStore.keep(
        id: String,
        latest: List<SourceManga>,
        popular: List<SourceManga> = latest,
    ) {
        record(id, latest, SourceMedium.Comics, CatalogFeed.Latest, firstPage = true)
        record(id, popular, SourceMedium.Comics, CatalogFeed.Popular, firstPage = true)
    }

    private fun run(
        sources: List<InstalledSource>,
        rules: ContentRules = ContentRules(),
        setup: suspend (FakeCatalogStore) -> Unit = {},
        block: suspend Rig.() -> Unit,
    ) {
        val main = StandardTestDispatcher()
        Dispatchers.setMain(main)
        try {
            runTest(main) {
                val store = FakeCatalogStore()
                setup(store)
                val rig = Rig(this, sources, rules, store, FakeCatalogCrawl())
                rig.settle()
                rig.block()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `the same work from two sources is one card that names both`() =
        run(
            sources = listOf(testInstalled("a"), testInstalled("b")),
            setup = { store ->
                store.keep("a", listOf(testManga("1", "Solo Leveling", chapterCount = 100), testManga("2", "Tower of God")))
                store.keep("b", listOf(testManga("9", "SOLO LEVELING", chapterCount = 180)))
            },
        ) {
            assertEquals(2, state.catalogueCount)
            val solo = state.catalogue.first { it.title == "Solo Leveling" }
            assertEquals(2, solo.sourceCount)
            assertEquals(180, solo.chapterCount)
            assertEquals("a", solo.series.sourceId)
        }

    @Test
    fun `latest comes from the latest ranks and popular from the popular ranks`() =
        run(
            sources = listOf(testInstalled("a")),
            setup = { it.keep("a", latest = listOf(testManga("n", "Newest One")), popular = listOf(testManga("p", "Most Popular"))) },
        ) {
            assertEquals("Newest One", state.latest.first().title)
            assertEquals("Most Popular", state.popular.first().title)
        }

    @Test
    fun `a disabled source is not shown`() =
        run(
            sources = listOf(testInstalled("a"), testInstalled("off", enabled = false)),
            setup = {
                it.keep("a", listOf(testManga("1", "Alpha Title")))
                it.keep("off", listOf(testManga("2", "Hidden Title")))
            },
        ) {
            assertEquals(listOf("Alpha Title"), state.catalogue.map { it.title })
            assertEquals(1, state.sourceCount)
        }

    @Test
    fun `a work the rules hide in any source is left out whole`() =
        run(
            sources = listOf(testInstalled("a"), testInstalled("b")),
            setup = {
                it.keep("a", listOf(testManga("1", "Solo Leveling"), testManga("2", "Tower of God")))
                it.keep("b", listOf(testManga("9", "Solo Leveling", contentRating = ContentRating.Restricted, chapterCount = 999)))
            },
        ) {
            assertEquals(listOf("Tower of God"), state.catalogue.map { it.title })
        }

    @Test
    fun `opening asks the crawl for first pages and the page fetches none itself`() =
        run(sources = listOf(testInstalled("a"))) {
            assertEquals(1, crawl.requests)
            assertEquals(0, crawl.refreshes)
        }

    @Test
    fun `a pull to refresh asks the crawl for the first pages now`() =
        run(sources = listOf(testInstalled("a"))) {
            send(MergedCatalogueEvent.Refresh)

            assertEquals(1, crawl.refreshes)
        }

    @Test
    fun `the crawl progress shows in the state`() =
        run(sources = listOf(testInstalled("a"))) {
            crawl.set(CatalogProgress(titles = 48_210, sourcesDone = 391, sourcesTotal = 412, building = true))
            settle()

            assertEquals(48_210, state.progress.titles)
            assertEquals(391, state.progress.sourcesDone)
            assertTrue(state.isBuilding)
        }

    @Test
    fun `while building the rows are read again at most every three seconds`() =
        run(
            sources = listOf(testInstalled("a")),
            setup = { it.keep("a", listOf(testManga("1", "Alpha Title"))) },
        ) {
            crawl.set(CatalogProgress(building = true, titles = 1))
            settle()
            val first = store.pageCalls
            repeat(5) { round ->
                store.keep("a", listOf(testManga("${round + 10}", "Title $round")))
                crawl.set(CatalogProgress(building = true, titles = 2 + round))
                advance(500)
            }

            // One read at the first edge and one at the trailing edge, not one per write.
            assertTrue(store.pageCalls - first <= 4 * 2, "reads ${store.pageCalls - first}")
            advance(3_100)
            assertEquals(6, state.catalogueCount)
        }

    @Test
    fun `when the build goes idle the rows are read at once`() =
        run(
            sources = listOf(testInstalled("a")),
            setup = { it.keep("a", listOf(testManga("1", "Alpha Title"))) },
        ) {
            crawl.set(CatalogProgress(building = true, titles = 1))
            settle()
            store.keep("a", listOf(testManga("2", "Beta Title")))
            crawl.set(CatalogProgress(building = false, titles = 2))
            dispatcher.scheduler.runCurrent()

            assertEquals(2, state.catalogueCount)
        }

    @Test
    fun `equal ranks order by newest seen and not by title`() =
        run(
            sources = listOf("a", "b", "c", "d").map { testInstalled(it) },
            setup = { store ->
                // Each source has a rank 0 title; the one recorded last was seen last.
                store.keep("a", listOf(testManga("1", "Zulu")))
                store.keep("b", listOf(testManga("2", "Alpha")))
                store.keep("c", listOf(testManga("3", "Mike")))
                store.keep("d", listOf(testManga("4", "Bravo")))
            },
        ) {
            assertEquals(listOf("Bravo", "Mike", "Alpha", "Zulu"), state.latest.map { it.title })
            assertEquals(listOf("Bravo", "Mike", "Alpha", "Zulu"), state.popular.map { it.title })
        }

    @Test
    fun `the kind switch narrows every row`() =
        run(
            sources = listOf(testInstalled("c"), testInstalled("n", medium = SourceMedium.Novel)),
            setup = {
                it.keep("c", listOf(testManga("1", "Comic Title")))
                it.record("n", listOf(testManga("2", "Novel Title")), SourceMedium.Novel, CatalogFeed.Latest, firstPage = true)
            },
        ) {
            send(MergedCatalogueEvent.SetKind(CatalogKind.Novels))
            assertEquals(listOf("Novel Title"), state.catalogue.map { it.title })
            assertTrue(state.catalogue.single().novel)
            assertEquals(1, state.catalogueCount)
        }

    @Test
    fun `genre rows count works and open the grid on that tag`() =
        run(
            sources = listOf(testInstalled("a"), testInstalled("b")),
            setup = {
                it.keep("a", listOf(testManga("1", "Kiss Me", tags = listOf("Romance")), testManga("2", "Fight", tags = listOf("Action"))))
                it.keep("b", listOf(testManga("9", "Kiss Me", tags = listOf("romance"))))
            },
        ) {
            val romance = state.genres.first { it.tag == "Romance" }
            assertEquals(1, romance.count)
            send(MergedCatalogueEvent.SeeAll(CatalogOrder.Popular, romance.tag))
            val open = assertIs<CatalogueDestination.OpenGrid>(state.navRequest?.destination)
            assertEquals("Romance", open.tag)
        }

    private fun many(
        count: Int,
        tag: String = "Action",
    ) = List(count) {
        testManga("t$it", "Title ${it.toString().padStart(2, '0')}", tags = listOf(tag))
    }

    private suspend fun Rig.choose(change: (CatalogueLayout) -> CatalogueLayout) {
        appearance.update { it.copy(catalogue = change(it.catalogue)) }
        settle()
    }

    @Test
    fun `the page shows the default layout until a choice is made`() =
        run(sources = listOf(testInstalled("a"))) {
            assertEquals(CatalogueLayout.Default, state.layout)
        }

    @Test
    fun `a row switched off is empty and the others stay`() =
        run(
            sources = listOf(testInstalled("a")),
            setup = { it.keep("a", many(4)) },
        ) {
            choose { it.withRow(CatalogueRow.Popular, false) }

            assertTrue(state.popular.isEmpty())
            assertEquals(4, state.latest.size)
            assertEquals(4, state.catalogue.size)
            assertTrue(state.genres.isNotEmpty())
        }

    @Test
    fun `each row can be switched off on its own`() =
        run(
            sources = listOf(testInstalled("a")),
            setup = { it.keep("a", many(4)) },
        ) {
            choose { it.withRow(CatalogueRow.Latest, false) }
            assertTrue(state.latest.isEmpty() && state.popular.isNotEmpty() && state.catalogue.isNotEmpty())
            choose { it.withRow(CatalogueRow.Latest, true).withRow(CatalogueRow.YourCatalogue, false) }
            assertTrue(state.latest.isNotEmpty() && state.catalogue.isEmpty())
            assertEquals(4, state.catalogueCount)
            choose { it.withRow(CatalogueRow.YourCatalogue, true).withRow(CatalogueRow.Genres, false) }
            assertTrue(state.genres.isEmpty() && state.latest.isNotEmpty())
        }

    @Test
    fun `a row switched back on fills again`() =
        run(
            sources = listOf(testInstalled("a")),
            setup = { it.keep("a", many(4)) },
        ) {
            choose { it.withRow(CatalogueRow.Popular, false) }
            assertTrue(state.popular.isEmpty())

            choose { it.withRow(CatalogueRow.Popular, true) }

            assertEquals(4, state.popular.size)
        }

    @Test
    fun `a row holds as many titles as the layout says`() =
        run(
            sources = listOf(testInstalled("a")),
            setup = { it.keep("a", many(24)) },
        ) {
            assertEquals(15, state.latest.size)

            choose { it.copy(rowSize = 10) }
            assertEquals(10, state.latest.size)
            assertEquals(10, state.popular.size)
            assertEquals(
                10,
                state.genres
                    .first()
                    .cards.size,
            )

            choose { it.copy(rowSize = 24) }
            assertEquals(24, state.latest.size)
        }

    @Test
    fun `the genre rows follow the count in the layout`() =
        run(
            sources = listOf(testInstalled("a")),
            setup = { store ->
                val tags = listOf("A", "B", "C", "D", "E", "F", "G", "H", "I", "J")
                store.keep("a", tags.mapIndexed { i, tag -> testManga("g$i", "Work $i", tags = listOf(tag)) })
            },
        ) {
            assertEquals(6, state.genres.size)

            choose { it.copy(genreRows = 3) }
            assertEquals(3, state.genres.size)

            choose { it.copy(genreRows = 9) }
            assertEquals(9, state.genres.size)
        }

    @Test
    fun `the catalogue count is not changed by which rows show`() =
        run(
            sources = listOf(testInstalled("a")),
            setup = { it.keep("a", many(7)) },
        ) {
            choose { it.withRow(CatalogueRow.YourCatalogue, false).withRow(CatalogueRow.Latest, false) }

            assertEquals(7, state.catalogueCount)
            assertFalse(state.isEmpty)
        }

    @Test
    fun `the layout the page shows is the one in Appearance`() =
        run(sources = listOf(testInstalled("a"))) {
            val chosen = CatalogueLayout(coverSize = CatalogueCoverSize.Large, sourceBadge = false, edgeBlur = CatalogueEdgeBlur.Strong)

            choose { chosen }

            assertEquals(chosen, state.layout)
        }

    @Test
    fun `the kind switch keeps the layout`() =
        run(
            sources = listOf(testInstalled("a")),
            setup = { it.keep("a", many(3)) },
        ) {
            choose { it.withRow(CatalogueRow.Popular, false) }

            send(MergedCatalogueEvent.SetKind(CatalogKind.Comics))

            assertTrue(state.popular.isEmpty())
            assertEquals(3, state.latest.size)
        }

    @Test
    fun `a comic and its novel are two cards that each carry their kind`() =
        run(
            sources = listOf(testInstalled("a"), testInstalled("n", medium = SourceMedium.Novel)),
            setup = {
                it.keep("a", listOf(testManga("1", "I Met the Male Lead in Prison")))
                it.record(
                    "n",
                    listOf(testManga("2", "I Met the Male Lead in Prison")),
                    SourceMedium.Novel,
                    CatalogFeed.Latest,
                    firstPage = true,
                )
            },
        ) {
            val cards = state.catalogue
            assertEquals(2, cards.size)
            assertEquals(CatalogKindMark.Comic, cards.first { !it.novel }.kindMark)
            assertEquals(CatalogKindMark.Novel, cards.first { it.novel }.kindMark)
        }

    @Test
    fun `a plain comic carries no mark and a novel alone says it is a novel`() =
        run(
            sources = listOf(testInstalled("a"), testInstalled("n", medium = SourceMedium.Novel)),
            setup = {
                it.keep("a", listOf(testManga("1", "Only Comic")))
                it.record("n", listOf(testManga("2", "Only Novel")), SourceMedium.Novel, CatalogFeed.Latest, firstPage = true)
            },
        ) {
            assertEquals(null, state.catalogue.first { !it.novel }.kindMark)
            assertEquals(CatalogKindMark.Novel, state.catalogue.first { it.novel }.kindMark)
        }

    @Test
    fun `with one kind chosen the card does not name the other kind`() =
        run(
            sources = listOf(testInstalled("a"), testInstalled("n", medium = SourceMedium.Novel)),
            setup = {
                it.keep("a", listOf(testManga("1", "I Met the Male Lead in Prison")))
                it.record(
                    "n",
                    listOf(testManga("2", "I Met the Male Lead in Prison")),
                    SourceMedium.Novel,
                    CatalogFeed.Latest,
                    firstPage = true,
                )
            },
        ) {
            send(MergedCatalogueEvent.SetKind(CatalogKind.Comics))

            assertEquals(null, state.catalogue.single().kindMark)
        }

    @Test
    fun `the titles on show are asked of the title databases`() =
        run(
            sources = listOf(testInstalled("a"), testInstalled("n", medium = SourceMedium.Novel)),
            setup = {
                it.keep("a", listOf(testManga("1", "Omniscient Reader"), testManga("2", "Solo Leveling")))
                it.record("n", listOf(testManga("3", "Lord of Mysteries")), SourceMedium.Novel, CatalogFeed.Latest, firstPage = true)
            },
        ) {
            val asked = identity.wanted.toSet()

            assertTrue(WantedName("Omniscient Reader", false) in asked)
            assertTrue(WantedName("Solo Leveling", false) in asked)
            assertTrue(WantedName("Lord of Mysteries", true) in asked, "a novel is asked as a novel")
        }

    @Test
    fun `two names a database says are one work become one card when it answers`() =
        run(
            sources = listOf(testInstalled("a"), testInstalled("b")),
            setup = {
                it.keep("a", listOf(testManga("1", "Omniscient Reader", chapterCount = 200)))
                it.keep("b", listOf(testManga("2", "Omniscient Reader's Viewpoint", chapterCount = 550)))
            },
        ) {
            assertEquals(2, state.catalogue.size)
            assertEquals(2, state.catalogueCount)

            identity.learn("omniscientreader", "omniscientreadersviewpoint")
            settle()

            val card = state.catalogue.single()
            assertEquals(2, card.sourceCount)
            assertEquals(550, card.chapterCount)
            assertEquals(1, state.catalogueCount)
            assertEquals(1, state.latest.size)
            assertEquals(1, state.popular.size)
        }

    @Test
    fun `a joined work keeps its comic and its novel apart and marked`() =
        run(
            sources = listOf(testInstalled("a"), testInstalled("b"), testInstalled("n", medium = SourceMedium.Novel)),
            setup = {
                it.keep("a", listOf(testManga("1", "Omniscient Reader")))
                it.keep("b", listOf(testManga("2", "Omniscient Reader's Viewpoint")))
                it.record(
                    "n",
                    listOf(testManga("3", "Omniscient Reader's Viewpoint")),
                    SourceMedium.Novel,
                    CatalogFeed.Latest,
                    firstPage = true,
                )
            },
        ) {
            identity.learn("omniscientreader", "omniscientreadersviewpoint")
            settle()

            val cards = state.catalogue
            assertEquals(2, cards.size)
            val comic = cards.first { !it.novel }
            val novel = cards.first { it.novel }
            assertEquals(2, comic.sourceCount)
            assertEquals(CatalogKindMark.Comic, comic.kindMark)
            assertEquals(CatalogKindMark.Novel, novel.kindMark)
        }
}
