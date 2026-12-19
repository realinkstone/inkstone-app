package moe.boundless.integration

import kotlinx.coroutines.delay
import moe.boundless.core.common.LogLevel
import moe.boundless.core.model.library.LibraryOrder
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibrarySortKey
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.testing.scaledBudget
import moe.boundless.feature.library.LibraryEvent
import moe.boundless.feature.library.LibraryPhase
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The Library at the size the design budgets for (sections 7.5, 8 and 11): ten thousand saved titles on ten sources, a thousand
 * of them read to the end, which is half a million read marks, on a database file under the settings of a device. Every
 * figure is the best of runs after warm ups, or a percentile over many calls, and scaled by `scaledBudget` for a slower binary.
 * The measured figures are printed, and the numbers worth keeping are in docs/performance/library.md.
 */
class LibraryScaleTest {
    private val titles = 10_000
    private val readToEnd = 1_000
    private val seed = LibrarySeed(titles = titles, sources = 10, readToEndPerBlock = 10, chaptersWhenRead = 500)

    private fun report(
        what: String,
        took: Duration,
    ) = println("SCALE $what: $took")

    @Test
    fun `the seeded database is the size of the design and its counts are true`() =
        flowTest { graph ->
            val (_, took) = timed { graph.sql.seedLibrary(seed) }
            report("seeding ten thousand titles and half a million marks", took)

            assertEquals(titles.toLong(), graph.sql.scalar("SELECT COUNT(*) FROM libraryEntryEntity"))
            assertEquals(500_000L, graph.sql.scalar("SELECT COUNT(*) FROM readChapterEntity"))
            assertEquals(
                readToEnd.toLong(),
                graph.sql.scalar("SELECT COUNT(*) FROM libraryEntryEntity WHERE readCount = knownChapterCount"),
            )
            assertEquals(0L, graph.sql.inconsistentTitles())
        }

    @Test
    fun `an indexed page of each of the eight sorts and the Continue row and the source pills stay within their store budgets`() =
        flowTest { graph ->
            graph.sql.seedLibrary(seed)
            val sorts =
                listOf(
                    LibrarySortKey.Title,
                    LibrarySortKey.DateAdded,
                    LibrarySortKey.LastRead,
                    LibrarySortKey.ChapterCount,
                    LibrarySortKey.TrackerScore,
                    LibrarySortKey.LatestUpdated,
                    LibrarySortKey.UnreadCount,
                    LibrarySortKey.NewChapters,
                )
            for (key in sorts) {
                for (descending in listOf(false, true)) {
                    val query = LibraryQuery(order = LibraryOrder.By(key, descending))
                    // Walk to the end so the pages are deep: the figure is a percentile over every page of the table.
                    val samples = ArrayList<Duration>()
                    var cursor: moe.boundless.core.model.library.LibraryCursor? = null
                    var rows = 0
                    do {
                        val (page, took) = timed { graph.pages.page(query, cursor, 60).ok() }
                        samples += took
                        rows += page.rows.size
                        cursor = page.next
                    } while (cursor != null)
                    assertEquals(titles, rows, "$key $descending reached every title once")
                    val p95 = percentile(samples, 95)
                    report("page of $key descending=$descending, p95 over ${samples.size} pages", p95)
                    assertTrue(p95 < scaledBudget(5.milliseconds), "$key $descending page p95 $p95 is over 5 ms")
                }
            }
            // One call is a cold call and the Continue row is a short query a busy machine can stretch, so these are the median
            // of thirty calls after a few to warm up. The pages above are the 95th percentile of 167.
            repeat(3) {
                graph.pages.continueReading(12).ok()
                graph.pages.sourceOptions().ok()
            }
            val continueMedian = percentile(List(30) { timed { graph.pages.continueReading(12).ok() }.second }, 50)
            val pillsMedian = percentile(List(30) { timed { graph.pages.sourceOptions().ok() }.second }, 50)
            report("continue row median", continueMedian)
            report("source pills median", pillsMedian)
            assertTrue(continueMedian < scaledBudget(5.milliseconds), "continue row median $continueMedian")
            assertTrue(pillsMedian < scaledBudget(5.milliseconds), "source pills median $pillsMedian")
        }

    @Test
    fun `the first page of the Library holder is on screen within its budget`() =
        flowTest { graph ->
            graph.sql.seedLibrary(seed)
            val timings = ArrayList<Duration>()
            repeat(WARM_UPS + RUNS) { run ->
                val (library, took) =
                    timed {
                        val screen = graph.libraryScreen()
                        screen.await("the first page") { it.phase == LibraryPhase.Ready && it.cards.size == 60 }
                        screen
                    }
                assertEquals(titles, library.state.totalTitles)
                assertEquals(10, library.state.sourcePills.size)
                library.leave()
                if (run >= WARM_UPS) timings += took
            }
            val best = timings.min()
            report("first page of the holder, best of $RUNS", best)
            assertTrue(best < scaledBudget(50.milliseconds), "the first page took $best at best of $RUNS runs")
        }

    @Test
    fun `scrolling the Library to its end with LoadMore reads every title once and each step stays within its budget`() =
        flowTest { graph ->
            graph.sql.seedLibrary(seed)
            val library = graph.libraryScreen()
            library.await("the first page") { it.cards.size == 60 }
            val steps = ArrayList<Duration>()
            val (_, total) =
                timed {
                    while (library.state.paging.hasMore) {
                        val held = library.state.cards.size
                        val (_, took) =
                            timed {
                                library.send(LibraryEvent.LoadMore)
                                library.await("the next page") { it.cards.size > held || !it.paging.hasMore }
                            }
                        steps += took
                    }
                }
            val end = library.state
            assertEquals(titles, end.cards.size)
            assertEquals(
                titles,
                end.cards
                    .map { it.key }
                    .toSet()
                    .size,
            )
            val p95 = percentile(steps, 95)
            report("scroll to the end, ${steps.size} steps, total", total)
            report("scroll step p95", p95)
            assertTrue(p95 < scaledBudget(25.milliseconds), "a LoadMore step p95 $p95")
            assertTrue(total < scaledBudget(3.seconds), "the scroll to the end took $total")
        }

    @Test
    fun `a thousand selected titles with half a million marks are marked unread in one call within the budget of the read marks`() =
        flowTest { graph ->
            graph.sql.seedLibrary(seed)
            val library = graph.libraryScreen()
            library.await("the first page") { it.cards.size == 60 }
            library.send(LibraryEvent.SetProgressFilter(LibraryProgressFilter.Completed))
            library.await("the completed chip") { it.narrowing.progress == LibraryProgressFilter.Completed && it.cards.isNotEmpty() }
            val completed = library.loadEverything(readToEnd)
            library.send(LibraryEvent.StartSelection(completed.cards.first().key))
            library.send(LibraryEvent.SelectAll)
            library.await("a thousand picked") { it.selection.count == readToEnd }

            val (done, took) =
                timed {
                    library.send(LibraryEvent.MarkSelectedUnread)
                    library.await("the marks taken off", timeout = 60.seconds) { it.message != null && it.bulk == null }
                }

            report("mark a thousand titles unread (500,000 marks)", took)
            assertEquals("Marked 500000 chapters as unread.", done.message?.text)
            assertEquals(0L, graph.sql.scalar("SELECT COUNT(*) FROM readChapterEntity"))
            assertEquals(0L, graph.sql.inconsistentTitles())
            // Design 8 budgets a hundred series of 500 chapters at 1.5 s in one transaction, and nothing scales with the library.
            assertTrue(took < scaledBudget(15.seconds), "a thousand titles took $took")
        }

    @Test
    fun `pull to refresh checks ten thousand titles against a fake source within the budget of the update check`() {
        val runtime = ScaleRuntime()
        flowTest(extra = module { single<SourceRuntime> { runtime } }) { graph ->
            graph.sql.seedLibrary(seed)
            (0 until seed.sources).forEach {
                graph.install(PublishedSource(id = "s$it", code = "module.exports.Source = class {};", name = "Source $it"))
            }
            val library = graph.libraryScreen()
            library.await("the first page") { it.cards.size == 60 }
            // The Library is put away for the check. A started Library asks the database for the counts of its rail again after
            // every one of the 1,250 commits, and on this JVM driver (a connection for each thread) that makes a batch lose its
            // snapshot to SQLITE_BUSY when the machine is busy. The device drivers write through one connection and do not.
            library.send(LibraryEvent.ScreenStopped)
            delay(200.milliseconds)

            // Nothing new anywhere: every title is asked and only the time it was asked is written.
            val (quiet, quietTook) =
                timed {
                    library.send(LibraryEvent.CheckForUpdates)
                    library.await("the answer", timeout = 60.seconds) { it.message != null }
                }
            report("check of ten thousand titles with nothing new", quietTook)
            assertEquals("Your library is up to date.", quiet.message?.text)
            assertEquals(titles, runtime.asked)
            assertEquals(0L, graph.sql.scalar("SELECT COUNT(*) FROM libraryEntryEntity WHERE lastCheckedAtEpochMillis = 0"))
            assertEquals(0L, graph.sql.scalar("SELECT COUNT(*) FROM libraryEntryEntity WHERE newChapterCount > 0"))

            // Every title gains a chapter: the worst case writes a count, an unread number and a date for each.
            runtime.extraChapters = 1
            graph.clock.advance(1.hours)
            val (report, busyTook) = timed { graph.updateRunner.run(LibraryUpdateRequest(UpdateTrigger.Manual)).ok() }
            report("check of ten thousand titles that each gained a chapter", busyTook)
            assertEquals(titles, report.checked)
            assertEquals(titles, report.updated)
            assertEquals(titles, report.arrivals.size)
            assertEquals(titles.toLong(), graph.sql.scalar("SELECT COUNT(*) FROM libraryEntryEntity WHERE newChapterCount = 1"))
            assertEquals(0L, graph.sql.inconsistentTitles())
            assertTrue(graph.log.entries.none { it.level == LogLevel.Error }, "a write failed: ${graph.log.entries}")

            // Design 11 budgets the runner at 500 ms for ten thousand candidates against a fake library. The real database adds
            // the writes: results go in batches of eight titles, which is 1,250 transactions, and those cost about 1.7 s of the
            // figure on the JVM (the same observations in batches of a hundred take 0.2 s). The budgets below are a guard
            // against a regression and not the design's figure, which the report of this task names as a finding.
            assertTrue(quietTook < scaledBudget(QUIET_CHECK_BUDGET), "a check with nothing new took $quietTook")
            assertTrue(busyTook < scaledBudget(BUSY_CHECK_BUDGET), "a check that found a chapter in every title took $busyTook")
        }
    }

    private companion object {
        val QUIET_CHECK_BUDGET = 6.seconds
        val BUSY_CHECK_BUDGET = 10.seconds
        const val WARM_UPS = 2
        const val RUNS = 5
    }
}
