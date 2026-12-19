@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.data.library.pages

import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.CategoryOptions
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.core.model.library.ChapterObservation
import moe.boundless.data.library.FixedClock
import moe.boundless.data.library.entries.SqlCategoryRepository
import moe.boundless.data.library.entries.SqlLibraryRepository
import moe.boundless.data.library.sql.SeriesStats
import moe.boundless.data.library.sql.SqlReadMarks
import moe.boundless.data.testing.testNewEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `LibraryPages.changes` ticks after every write to the saved titles, the shelves or the memberships, with no value behind a tick,
 * so nothing is compared or dropped: a write that changes nothing a page shows still ticks. A burst is one tick, collecting emits
 * nothing, and a collector that stops lets go of the database.
 */
class LibraryChangesTest {
    private class Writers(
        env: PagesEnv,
    ) {
        val clock = FixedClock(5_000L)
        val library = SqlLibraryRepository(env.database, env.dispatchers, env.log, clock)
        private var shelfNumber = 0
        val shelves = SqlCategoryRepository(env.database, env.dispatchers, env.log, clock, newId = { "shelf-${++shelfNumber}" })
        val marks = SqlReadMarks(env.database, env.dispatchers, clock)
        val stats = SeriesStats(env.database)
    }

    private val title = SeriesRef("ext", "m1")

    private suspend fun PagesEnv.ticking(
        setup: suspend Writers.() -> Unit = {},
        write: suspend Writers.() -> Unit,
    ) {
        val writers = Writers(this)
        writers.setup()
        pages.changes.test {
            expectNoEvents()
            writers.write()
            awaitItem()
            cancelAndIgnoreRemainingEvents()
        }
    }

    private suspend fun Writers.save() {
        library.add(testNewEntry("m1", known = 10)).ok()
    }

    @Test
    fun `collecting emits nothing`() =
        runTest {
            withPages {
                pages.changes.test { expectNoEvents() }
            }
        }

    @Test
    fun `adding a title ticks`() = runTest { withPages { ticking { library.add(testNewEntry("m1")).ok() } } }

    @Test
    fun `removing a title ticks`() = runTest { withPages { ticking(setup = { save() }) { library.remove(listOf(title)).ok() } } }

    @Test
    fun `pinning a title ticks`() = runTest { withPages { ticking(setup = { save() }) { library.setPinned(listOf(title), true).ok() } } }

    @Test
    fun `a read mark of a saved title ticks`() =
        runTest {
            withPages { ticking(setup = { save() }) { marks.markRead(title, listOf("c1")).ok() } }
        }

    @Test
    fun `applying observations ticks`() =
        runTest {
            withPages {
                ticking(setup = { save() }) {
                    library
                        .applyObservations(
                            listOf(ChapterObservation(title, count = 12, latestChapterAtEpochMillis = 900L, estimate = null)),
                            6_000L,
                        ).ok()
                }
            }
        }

    @Test
    fun `marking a title checked ticks`() =
        runTest {
            withPages { ticking(setup = { save() }) { library.markChecked(listOf(title), 6_000L).ok() } }
        }

    @Test
    fun `a history row of a saved title ticks once its stats are refreshed`() =
        runTest {
            withPages {
                ticking(setup = { save() }) {
                    database.transaction {
                        database.readingHistoryEntityQueries.insertEntry(
                            sourceId = "ext",
                            mangaId = "m1",
                            chapterId = "c1",
                            sourceLabel = "ext",
                            title = "Title m1",
                            subtitle = "Chapter 1",
                            chapterIndex = 0L,
                            chapterNumber = 1.0,
                            progressFraction = 0.4,
                            timeReadMs = 0L,
                            isNovel = 0L,
                            timestampEpochMillis = 7_000L,
                            updatedAtEpochMillis = 7_000L,
                            coverUrl = null,
                            contentRating = null,
                        )
                        stats.refresh(title)
                    }
                }
            }
        }

    @Test
    fun `creating a shelf ticks`() = runTest { withPages { ticking { shelves.create("Reading").ok() } } }

    @Test
    fun `renaming a shelf ticks and so does renaming it to its own name`() =
        runTest {
            withPages {
                val writers = Writers(this)
                val shelf = writers.shelves.create("Reading").ok()
                pages.changes.test {
                    writers.shelves.rename(shelf.id, "Reading again").ok()
                    awaitItem()
                    writers.shelves.rename(shelf.id, "Reading again").ok()
                    awaitItem()
                    cancelAndIgnoreRemainingEvents()
                }
            }
        }

    @Test
    fun `giving a shelf other options ticks`() =
        runTest {
            withPages {
                val writers = Writers(this)
                val shelf = writers.shelves.create("Reading").ok()
                pages.changes.test {
                    writers.shelves
                        .setOptions(
                            shelf.id,
                            CategoryOptions(
                                trackUpdates = false,
                                sortMode = CategorySortMode.Title,
                                sortDescending = true,
                                showInLibrary = false,
                            ),
                        ).ok()
                    awaitItem()
                    cancelAndIgnoreRemainingEvents()
                }
            }
        }

    @Test
    fun `filing a title on a shelf ticks`() =
        runTest {
            withPages {
                val writers = Writers(this)
                writers.save()
                val shelf = writers.shelves.create("Reading").ok()
                pages.changes.test {
                    writers.shelves.assign(listOf(title), add = setOf(shelf.id), remove = emptySet()).ok()
                    awaitItem()
                    cancelAndIgnoreRemainingEvents()
                }
            }
        }

    @Test
    fun `every write ticks again though no value is compared`() =
        runTest {
            withPages {
                val writers = Writers(this)
                writers.save()
                pages.changes.test {
                    repeat(3) {
                        writers.library.markChecked(listOf(title), 6_000L).ok()
                        awaitItem()
                    }
                    cancelAndIgnoreRemainingEvents()
                }
            }
        }

    @Test
    fun `a burst of writes is conflated for a collector that has not run yet`() =
        runTest {
            withPages {
                val writers = Writers(this)
                writers.save()
                var ticks = 0
                val collector: Job = launch(StandardTestDispatcher(testScheduler)) { pages.changes.collect { ticks++ } }
                runCurrent()

                repeat(5) { writers.library.markChecked(listOf(title), 6_000L + it).ok() }
                runCurrent()

                // The collector was already woken for the first write, and the conflated channel keeps the latest of the rest.
                assertTrue(ticks in 1..2, "$ticks ticks for 5 writes")
                collector.cancel()
            }
        }

    @Test
    fun `a collector that stops lets go of the database`() =
        runTest {
            withPages {
                val collector: Job = launch(StandardTestDispatcher(testScheduler)) { pages.changes.collect { } }
                runCurrent()
                assertEquals(1, driver.activeListeners)

                collector.cancel()
                runCurrent()

                assertEquals(0, driver.activeListeners)
            }
        }
}
