package moe.boundless.data.sources.catalog

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.createInMemoryDriver
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.catalog.CatalogNames
import moe.boundless.core.testing.FakeClock
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.state.ImmediateDispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class CatalogIdentityResolverTest {
    private val clock = FakeClock()
    private val store = SqlCatalogStore(BoundlessDatabase(createInMemoryDriver()), ImmediateDispatchers, InMemoryErrorLog(), clock)
    private val enabled = MutableStateFlow(true)
    private val front = MutableStateFlow(true)

    private class Lookup(
        val answers: MutableMap<String, Outcome<CatalogNames?>> = HashMap(),
    ) : CatalogNameLookup {
        val asked = ArrayList<Pair<String, Boolean>>()

        override suspend fun namesOf(
            title: String,
            novel: Boolean,
        ): Outcome<CatalogNames?> {
            asked += title to novel
            return answers[title] ?: Outcome.Success(null)
        }
    }

    private val orv = CatalogNames("AniList:119257", listOf("Omniscient Reader's Viewpoint", "Omniscient Reader", "ORV"))

    private fun manga(
        id: String,
        title: String,
    ) = SourceManga(
        mangaId = id,
        title = title,
        image = null,
        headers = null,
        summary = null,
        tags = emptyList(),
        chapterCount = null,
        completed = false,
        publisher = null,
        status = null,
        contentRating = null,
        medium = null,
        author = null,
        communityRating = null,
        volumesId = null,
    )

    private fun TestScope.resolver(lookup: CatalogNameLookup) =
        // Its own scope on the test clock: advanceUntilIdle leaves a backgroundScope's work undone.
        CatalogIdentityResolver(
            store,
            lookup,
            enabled,
            front,
            clock,
            CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob()),
            gap = 1.seconds,
        )

    @Test
    fun `a title a database knows under another name is joined to its work`() =
        runTest {
            store.record("a", listOf(manga("1", "Omniscient Reader")), SourceMedium.Comics)
            store.record("b", listOf(manga("2", "Omniscient Reader's Viewpoint")), SourceMedium.Comics)
            val lookup = Lookup(hashMapOf("Omniscient Reader" to Outcome.Success(orv)))
            val resolver = resolver(lookup)
            var learned = 0
            CoroutineScope(Dispatchers.Unconfined + SupervisorJob()).launchCollect(resolver) { learned += 1 }

            resolver.want(listOf(WantedName("Omniscient Reader", false)))
            advanceUntilIdle()

            assertEquals(listOf("Omniscient Reader" to false), lookup.asked)
            assertEquals(1, learned)
            assertEquals(1, store.count(CatalogFilter(setOf("a", "b"))))
        }

    @Test
    fun `a name is asked once and a known one never again`() =
        runTest {
            val lookup = Lookup(hashMapOf("Omniscient Reader" to Outcome.Success(orv)))
            val resolver = resolver(lookup)

            repeat(3) {
                resolver.want(listOf(WantedName("Omniscient Reader", false)))
                advanceUntilIdle()
            }
            clock.advance(400.days)
            resolver.want(listOf(WantedName("Omniscient Reader", false)))
            advanceUntilIdle()

            assertEquals(1, lookup.asked.size)
        }

    @Test
    fun `a name no database knew is asked again only after a month`() =
        runTest {
            val lookup = Lookup()
            val resolver = resolver(lookup)

            resolver.want(listOf(WantedName("Some Obscure Title", false)))
            advanceUntilIdle()
            clock.advance(2.days)
            resolver.want(listOf(WantedName("Some Obscure Title", false)))
            advanceUntilIdle()
            assertEquals(1, lookup.asked.size)

            clock.advance(31.days)
            resolver.want(listOf(WantedName("Some Obscure Title", false)))
            advanceUntilIdle()
            assertEquals(2, lookup.asked.size)
        }

    @Test
    fun `a comic and a novel of one name are two questions`() =
        runTest {
            val lookup = Lookup()
            val resolver = resolver(lookup)

            resolver.want(listOf(WantedName("Same Name Here", false), WantedName("Same Name Here", true)))
            advanceUntilIdle()

            assertEquals(setOf("Same Name Here" to false, "Same Name Here" to true), lookup.asked.toSet())
        }

    @Test
    fun `names are asked one at a time a gap apart`() =
        runTest {
            val lookup = Lookup()
            val resolver = resolver(lookup)

            resolver.want(listOf(WantedName("Alpha Title", false), WantedName("Beta Title", false), WantedName("Gamma Title", false)))
            advanceTimeBy(500)
            assertEquals(1, lookup.asked.size, "the first goes at once")

            advanceTimeBy(1_000)
            assertEquals(2, lookup.asked.size)

            advanceUntilIdle()
            assertEquals(3, lookup.asked.size)
        }

    @Test
    fun `the newest wants are asked first`() =
        runTest {
            val lookup = Lookup()
            val resolver = resolver(lookup)
            front.value = false
            resolver.want(listOf(WantedName("Older One", false), WantedName("Older Two", false)))
            advanceUntilIdle()

            resolver.want(listOf(WantedName("Newer One", false), WantedName("Newer Two", false)))
            front.value = true
            advanceUntilIdle()

            assertEquals(listOf("Newer One", "Newer Two", "Older One", "Older Two"), lookup.asked.map { it.first })
        }

    @Test
    fun `nothing is asked while the setting is off or the app is behind`() =
        runTest {
            val lookup = Lookup()
            val resolver = resolver(lookup)
            enabled.value = false

            resolver.want(listOf(WantedName("Quiet Title", false)))
            advanceUntilIdle()
            assertEquals(0, lookup.asked.size)

            enabled.value = true
            front.value = false
            advanceUntilIdle()
            assertEquals(0, lookup.asked.size)

            front.value = true
            advanceUntilIdle()
            assertEquals(1, lookup.asked.size)
        }

    @Test
    fun `a failure is not kept and three in a row pause the asking`() =
        runTest {
            val lookup =
                Lookup(
                    hashMapOf(
                        "Fails One" to Outcome.Failure(AppError.Network("offline")),
                        "Fails Two" to Outcome.Failure(AppError.Network("offline")),
                        "Fails Three" to Outcome.Failure(AppError.Network("offline")),
                    ),
                )
            val resolver = resolver(lookup)

            resolver.want(
                listOf(
                    WantedName("Fails One", false),
                    WantedName("Fails Two", false),
                    WantedName("Fails Three", false),
                    WantedName("After Pause", false),
                ),
            )
            advanceTimeBy(30_000)
            assertEquals(3, lookup.asked.size, "the pause holds the fourth back")
            assertEquals(null, store.askedAbout("failsone", novel = false), "a failure is not an answer")

            advanceTimeBy(10.minutes.inWholeMilliseconds)
            advanceUntilIdle()
            assertEquals(4, lookup.asked.size)
        }

    @Test
    fun `a title too short to stand for a work is never asked`() =
        runTest {
            val lookup = Lookup()
            val resolver = resolver(lookup)

            resolver.want(listOf(WantedName("Ab", false), WantedName("!!!", false)))
            advanceUntilIdle()

            assertTrue(lookup.asked.isEmpty())
        }

    @Test
    fun `an answer that does not name the title asked joins nothing`() =
        runTest {
            store.record("a", listOf(manga("1", "Omniscient Reader Fan Fiction")), SourceMedium.Comics)
            store.record("b", listOf(manga("2", "Omniscient Reader's Viewpoint")), SourceMedium.Comics)
            val lookup = Lookup(hashMapOf("Omniscient Reader Fan Fiction" to Outcome.Success(orv)))
            val resolver = resolver(lookup)

            resolver.want(listOf(WantedName("Omniscient Reader Fan Fiction", false)))
            advanceUntilIdle()

            assertEquals(2, store.count(CatalogFilter(setOf("a", "b"))))
        }

    private fun CoroutineScope.launchCollect(
        identity: CatalogIdentity,
        onEach: () -> Unit,
    ) {
        launch(Dispatchers.Unconfined) { identity.learned.collect { onEach() } }
    }
}
