package moe.boundless.desktop.ui.series

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.ReadMarks
import moe.boundless.desktop.TestMain
import moe.boundless.desktop.ui.ScreenHolders
import moe.boundless.feature.library.CategoryAssignViewModel
import moe.boundless.feature.library.migration.MigrationSetupViewModel
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.SeriesViewModel
import moe.boundless.feature.series.sources.SeriesSourcesViewModel
import org.koin.core.parameter.parametersOf
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private class Probe : ViewModel() {
    var cleared = false

    public override fun onCleared() {
        cleared = true
    }
}

class TitleHoldersTest {
    @Test
    fun `the same title gets the same holder`() {
        val holders = ScreenHolders()
        val first = holders.ofTitle(Probe::class, "a") { Probe() }
        val again = holders.ofTitle(Probe::class, "a") { Probe() }

        assertSame(first, again)
        holders.close()
    }

    @Test
    fun `the oldest title holders are cleared once too many are open`() {
        val holders = ScreenHolders()
        val made = (1..14).map { holders.ofTitle(Probe::class, "t$it") { Probe() } }

        assertTrue(made[0].cleared && made[1].cleared, "the two oldest went")
        assertFalse(made[2].cleared)
        assertFalse(made.last().cleared)
        holders.close()
        assertTrue(made.all { it.cleared }, "closing the window clears the rest")
    }

    @Test
    fun `a title opened again counts as the newest and survives the ones after it`() {
        val holders = ScreenHolders()
        val first = holders.ofTitle(Probe::class, "first") { Probe() }
        val others = (1..10).map { holders.ofTitle(Probe::class, "o$it") { Probe() } }
        assertSame(first, holders.ofTitle(Probe::class, "first") { Probe() })

        val extra = (1..2).map { holders.ofTitle(Probe::class, "x$it") { Probe() } }

        assertFalse(first.cleared, "it was touched, so it is not the oldest")
        assertTrue(others[0].cleared)
        assertFalse(extra.last().cleared)
        holders.close()
    }

    @Test
    fun `a cleared title starts again with a holder of its own`() {
        val holders = ScreenHolders()
        val first = holders.ofTitle(Probe::class, "first") { Probe() }
        repeat(13) { holders.ofTitle(Probe::class, "n$it") { Probe() } }
        assertTrue(first.cleared)

        val back = holders.ofTitle(Probe::class, "first") { Probe() }

        assertNotSame(first, back)
        assertFalse(back.cleared)
        holders.close()
    }

    @Test
    fun `the window holders and the title holders do not share keys`() {
        val holders = ScreenHolders()
        val window = holders.of(Probe::class, "k") { Probe() }
        val title = holders.ofTitle(Probe::class, "k") { Probe() }

        assertNotSame(window, title)
        holders.close()
    }
}

/** The holders the page asks the graph for, made the way the page makes them, over the real graph and a real folder. */
@OptIn(ExperimentalCoroutinesApi::class)
class SeriesHoldersTest {
    private lateinit var world: SeriesWorld
    private val stores = mutableListOf<ViewModelStore>()

    @BeforeTest
    fun start() {
        // View models launch on the main dispatcher. A test has no window, so the default pool stands in for the UI thread.
        TestMain.set()
        world = SeriesWorld()
    }

    @AfterTest
    fun stop() {
        stores.forEach { it.clear() }
        world.close()
        TestMain.reset()
    }

    private inline fun <reified T : ViewModel> holder(noinline parameters: org.koin.core.parameter.ParametersDefinition): T {
        val store = ViewModelStore().also(stores::add)
        val factory = viewModelFactory { addInitializer(T::class) { world.koin.get<T>(parameters = parameters) } }
        return ViewModelProvider.create(store, factory)[T::class]
    }

    @Test
    fun `the page holder loads the title from its source`() =
        runBlocking {
            val series = holder<SeriesViewModel> { parametersOf(world.series) }

            val ready = withTimeout(30.seconds) { series.state.first { it.phase == SeriesPhase.Ready && it.chapters.rows.isNotEmpty() } }

            assertEquals("The Demon King's Friend", ready.header?.title)
            assertEquals(12, ready.chapters.total)
            assertEquals("A. Writer", ready.header?.author)
            assertEquals("c1", ready.resume?.chapterId, "a title nobody read starts at its first chapter")
            assertFalse(ready.resume?.isContinue ?: true)
        }

    @Test
    fun `a title of a source that is not installed is unavailable and never asks for chapters`() =
        runBlocking {
            val other = SeriesWorld(withSource = false)
            try {
                val store = ViewModelStore().also(stores::add)
                val factory =
                    viewModelFactory {
                        addInitializer(
                            SeriesViewModel::class,
                        ) { other.koin.get<SeriesViewModel>(parameters = { parametersOf(other.series) }) }
                    }
                val series = ViewModelProvider.create(store, factory)[SeriesViewModel::class]

                val state = withTimeout(30.seconds) { series.state.first { it.phase != SeriesPhase.Loading } }

                assertEquals(SeriesPhase.SourceUnavailable, state.phase)
                assertTrue(other.client.chaptersCalls.isEmpty())
            } finally {
                other.close()
            }
        }

    @Test
    fun `the sources, category and migration holders open for a title`() {
        val series = SeriesRef("alpha", "m1")
        holder<SeriesSourcesViewModel> { parametersOf(series) }
        holder<CategoryAssignViewModel> { parametersOf(listOf(series)) }
        holder<MigrationSetupViewModel> { parametersOf(listOf("alpha:m1")) }
    }
}

/** The write of a pick of several chapters, over the real database: one event, one write, every mark stored. */
@OptIn(ExperimentalCoroutinesApi::class)
class SeriesBulkMarksTest {
    @Test
    fun `chapters marked together are all stored and unmarked together are all removed`() {
        TestMain.set()
        val world = SeriesWorld()
        val store = ViewModelStore()
        try {
            val factory =
                viewModelFactory {
                    addInitializer(
                        SeriesViewModel::class,
                    ) { world.koin.get<SeriesViewModel>(parameters = { parametersOf(world.series) }) }
                }
            val series = ViewModelProvider.create(store, factory)[SeriesViewModel::class]
            val marks = world.koin.get<ReadMarks>()
            runBlocking {
                withTimeout(30.seconds) { series.state.first { it.phase == SeriesPhase.Ready && it.chapters.rows.isNotEmpty() } }

                series.onEvent(SeriesEvent.SetChaptersRead(listOf("c5", "c3", "c9"), read = true))
                val read = withTimeout(20.seconds) { marks.observe(world.series).first { it.readChapterIds.size == 3 } }
                assertEquals(setOf("c3", "c5", "c9"), read.readChapterIds)

                series.onEvent(SeriesEvent.SetChaptersRead(listOf("c5", "c9"), read = false))
                val left = withTimeout(20.seconds) { marks.observe(world.series).first { it.readChapterIds.size == 1 } }
                assertEquals(setOf("c3"), left.readChapterIds)
            }
        } finally {
            store.clear()
            world.close()
            TestMain.reset()
        }
    }
}
