package moe.boundless.data.sources.runtime

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.InstalledSource
import moe.boundless.data.sources.fakes.installedSource
import moe.boundless.data.sources.state.BuiltInAwareRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** A source built into the app is listed like an installed one, gets its client without an engine, and keeps out of the stored switches. */
@OptIn(ExperimentalCoroutinesApi::class)
class BuiltInSourcesTest {
    private class Local(
        private val client: SourceClient,
    ) : BuiltInSources {
        val present = MutableStateFlow(true)
        override val records: Flow<List<InstalledSource>> =
            kotlinx.coroutines.flow.combine(
                present,
                MutableStateFlow(Unit),
            ) { on, _ -> if (on) listOf(installedSource(id = "local", name = "Local Files").copy(builtIn = true)) else emptyList() }

        override fun clientFor(sourceId: String): SourceClient? = if (sourceId == "local") client else null
    }

    private class Part(
        private val id: String,
    ) : BuiltInSourcePart {
        override val records: Flow<List<InstalledSource>> = MutableStateFlow(listOf(installedSource(id = id).copy(builtIn = true)))

        override fun clientFor(sourceId: String): SourceClient? = if (sourceId == id) NoClient else null
    }

    @Test
    fun `parts join into one list and each id finds its own part`() =
        runTest {
            val all = CompositeBuiltInSources(listOf(Part("local"), Part("server:x")))
            assertEquals(listOf("local", "server:x"), all.records.first().map { it.id })
            assertSame(NoClient, all.clientFor("server:x"))
            assertNull(all.clientFor("server:y"))
            assertEquals(emptyList(), CompositeBuiltInSources(emptyList()).records.first())
        }

    @Test
    fun `the built in records follow the installed ones in the list`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a")
            h.install("b")
            val repository = BuiltInAwareRepository(h.store, Local(NoClient))

            assertEquals(listOf("a", "b", "local"), repository.installed.first().map { it.id })
            assertEquals(listOf(false, false, true), repository.installed.first().map { it.builtIn })
        }

    @Test
    fun `a built in source is found by id and an installed one still wins`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a")
            val repository = BuiltInAwareRepository(h.store, Local(NoClient))

            assertEquals(true, repository.get("local")?.builtIn)
            assertEquals("a", repository.get("a")?.id)
            assertNull(repository.get("nobody"))
        }

    @Test
    fun `when the built in source is absent only the installed ones are listed`() =
        runTest {
            val h = RuntimeHarness(this)
            h.install("a")
            val local = Local(NoClient).also { it.present.value = false }
            assertEquals(listOf("a"), BuiltInAwareRepository(h.store, local).installed.first().map { it.id })
            assertNull(BuiltInAwareRepository(h.store, local).get("local"))
        }

    @Test
    fun `the runtime hands out the built in client without loading an engine`() =
        runTest {
            val h = RuntimeHarness(this)
            val built = Local(NoClient)
            val runtime =
                DefaultSourceRuntime(
                    installed = h.store,
                    settings = h.settings,
                    loader = h.loader,
                    cache = h.cache,
                    errorLog = h.log,
                    dispatchers =
                        moe.boundless.data.sources.engine.SingleDispatcher(
                            kotlinx.coroutines.test.StandardTestDispatcher(testScheduler),
                        ),
                    builtIn = built,
                )

            val client = (runtime.clientFor("local") as Outcome.Success).value
            assertSame(NoClient, client)
            assertTrue(runtime.isLoaded("local"))
            assertTrue(h.loader.loaded.isEmpty())
            assertFalse(runtime.isLoaded("other"))
            assertEquals(AppError.NotFound("other is not installed."), (runtime.clientFor("other") as Outcome.Failure).error)
        }

    /** A client nothing calls: the tests only check which one the runtime returns. */
    private object NoClient : SourceClient {
        override val sourceId: String = "local"
        override val feeds = emptyList<moe.boundless.core.model.SourceFeed>()

        override suspend fun search(query: moe.boundless.core.model.SourceSearchQuery) = error("unused")

        override suspend fun similarTo(
            manga: moe.boundless.core.model.SourceManga,
            feed: String,
            limit: Int,
        ) = error("unused")

        override suspend fun details(mangaId: String) = error("unused")

        override suspend fun chapters(mangaId: String) = error("unused")

        override suspend fun chapterDates(mangaId: String) = error("unused")

        override suspend fun chapterPages(
            mangaId: String,
            chapterId: String,
            bypassCache: Boolean,
        ) = error("unused")
    }
}
