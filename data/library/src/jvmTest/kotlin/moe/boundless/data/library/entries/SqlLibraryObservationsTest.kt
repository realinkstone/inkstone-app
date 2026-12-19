package moe.boundless.data.library.entries

import kotlinx.coroutines.test.runTest
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ChapterObservation
import moe.boundless.core.model.library.ReleaseConfidence
import moe.boundless.core.model.library.ReleaseEstimate
import moe.boundless.data.library.sql.SeriesStats
import moe.boundless.data.testing.scaledBudget
import moe.boundless.data.testing.testNewEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * What an update check and a viewed chapter list write. Ports of `library_batch_writes_test` (a whole batch, nothing new, the
 * batch equals the one by one rules, each arrival once and never a baseline) and the count rules of `library_store_test`.
 */
class SqlLibraryObservationsTest {
    private val a = SeriesRef("ext", "a")
    private val b = SeriesRef("ext", "b")

    private fun seen(
        series: SeriesRef,
        count: Int?,
        latest: Long? = null,
        estimate: ReleaseEstimate? = null,
    ) = ChapterObservation(series, count, latest, estimate)

    private fun estimate(
        next: Long = 5_000L,
        interval: Long = 86_400_000L,
        samples: Int = 5,
        confidence: ReleaseConfidence = ReleaseConfidence.Medium,
    ) = ReleaseEstimate(interval, next, samples, confidence)

    @Test
    fun `the first total of a title is a quiet baseline`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", known = null))

                val result = library.applyObservations(listOf(seen(a, 40)), 500L).value()

                assertTrue(result.arrivals.isEmpty())
                assertEquals(1, result.changedTitles)
                assertEquals(40, library.get(a)?.knownChapterCount)
                assertEquals(0, library.get(a)?.newChapterCount)
            }
        }

    @Test
    fun `a rise reports exactly the difference and adds it to the new chapters`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", title = "Solo", known = 40, rating = ContentRating.Mature))
                sql("UPDATE libraryEntryEntity SET newChapterCount = 2")

                val result = library.applyObservations(listOf(seen(a, 43)), 500L).value()

                val arrival = result.arrivals.single()
                assertEquals(a, arrival.series)
                assertEquals("Solo", arrival.title)
                assertEquals(3, arrival.delta)
                assertEquals(ContentRating.Mature, arrival.contentRating)
                assertEquals(43, library.get(a)?.knownChapterCount)
                assertEquals(5, library.get(a)?.newChapterCount)
            }
        }

    @Test
    fun `a fall or an equal total changes nothing`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", known = 10))
                library.add(testNewEntry("b", known = 10))
                val before = library.get(a)

                val result = library.applyObservations(listOf(seen(a, 7), seen(b, 10)), 500L).value()

                assertTrue(result.arrivals.isEmpty())
                assertEquals(0, result.changedTitles)
                assertEquals(before?.copy(lastCheckedAtEpochMillis = 500L), library.get(a))
                assertEquals(10, library.get(b)?.knownChapterCount)
            }
        }

    @Test
    fun `the newest chapter date only moves forward`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", known = 3))

                library.applyObservations(listOf(seen(a, 3, latest = 900L)), 1L)
                assertEquals(900L, library.get(a)?.latestChapterAtEpochMillis)

                val older = library.applyObservations(listOf(seen(a, 3, latest = 400L)), 2L).value()
                assertEquals(900L, library.get(a)?.latestChapterAtEpochMillis)
                assertEquals(0, older.changedTitles)

                val newer = library.applyObservations(listOf(seen(a, 3, latest = 1_200L)), 3L).value()
                assertEquals(1_200L, library.get(a)?.latestChapterAtEpochMillis)
                assertEquals(1, newer.changedTitles)

                library.applyObservations(listOf(seen(a, 3, latest = null)), 4L)
                assertEquals(1_200L, library.get(a)?.latestChapterAtEpochMillis)
            }
        }

    @Test
    fun `a release estimate is written and then replaced and then retracted`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", known = 3))

                library.applyObservations(listOf(seen(a, 3, estimate = estimate(next = 5_000L))), 1L)
                val first = estimateQueries.selectForSeries("ext", "a").executeAsOne()
                assertEquals(5_000L, first.nextExpectedAtEpochMillis)
                assertEquals(86_400_000L, first.intervalMs)
                assertEquals(5L, first.sampleSize)
                assertEquals("Medium", first.confidence)

                library.applyObservations(listOf(seen(a, 3, estimate = estimate(next = 9_000L, confidence = ReleaseConfidence.High))), 2L)
                assertEquals(1, estimateQueries.selectAll().executeAsList().size)
                assertEquals(9_000L, estimateQueries.selectForSeries("ext", "a").executeAsOne().nextExpectedAtEpochMillis)
                assertEquals("High", estimateQueries.selectForSeries("ext", "a").executeAsOne().confidence)

                library.applyObservations(listOf(seen(a, 3, estimate = null)), 3L)
                assertNull(estimateQueries.selectForSeries("ext", "a").executeAsOneOrNull())
            }
        }

    @Test
    fun `the time of the check is set for every saved title and the update time never moves`() =
        runTest {
            withEnv(startAt = 100L) {
                library.add(testNewEntry("a", known = 3))
                library.add(testNewEntry("b", known = 3))
                clock.advanceTo(900L)

                library.applyObservations(listOf(seen(a, 8, latest = 700L), seen(b, 3)), 777L)

                for (series in listOf(a, b)) {
                    assertEquals(777L, library.get(series)?.lastCheckedAtEpochMillis)
                    assertEquals(100L, library.get(series)?.updatedAtEpochMillis)
                }
            }
        }

    @Test
    fun `a title that is not saved is skipped and its observation writes nothing`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", known = 3))

                val gone = seen(SeriesRef("ext", "gone"), 9, latest = 5L, estimate = estimate())

                val result = library.applyObservations(listOf(gone, seen(a, 5)), 10L).value()

                assertEquals(1, result.arrivals.size)
                assertEquals(1, result.changedTitles)
                assertEquals(1L, entryQueries.countAll().executeAsOne())
                assertTrue(estimateQueries.selectAll().executeAsList().isEmpty())
            }
        }

    @Test
    fun `an observation with no count still records the date the estimate and the check`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", known = 6))

                val result = library.applyObservations(listOf(seen(a, null, latest = 321L, estimate = estimate())), 99L).value()

                assertTrue(result.arrivals.isEmpty())
                assertEquals(6, library.get(a)?.knownChapterCount)
                assertEquals(321L, library.get(a)?.latestChapterAtEpochMillis)
                assertEquals(99L, library.get(a)?.lastCheckedAtEpochMillis)
                assertEquals(5_000L, estimateQueries.selectForSeries("ext", "a").executeAsOne().nextExpectedAtEpochMillis)
            }
        }

    @Test
    fun `the unread count and the progress follow a new total`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", known = 10))
                marks.markRead(a, listOf("c1", "c2", "c3"))
                db.database.transaction {
                    db.opened(a, "c4", number = 4.0, at = 600L, progress = 0.5)
                    SeriesStats(db.database).refresh(a)
                }
                assertEquals(7L, row(a).unreadCount)
                assertEquals(350L, row(a).progressPermille)

                library.applyObservations(listOf(seen(a, 14)), 1L)

                val stored = row(a)
                assertEquals(14L, stored.knownChapterCount)
                assertEquals(11L, stored.unreadCount)
                assertEquals(3L, stored.readCount)
                assertEquals(250L, stored.progressPermille)
            }
        }

    @Test
    fun `a batch gives the same result as one title at a time`() =
        runTest {
            withEnv {
                val titles = listOf("baseline", "rising", "same", "falling", "timeOnly", "olderTime")

                suspend fun seed() {
                    sql("DELETE FROM libraryEntryEntity")
                    for (title in titles) library.add(testNewEntry(title, known = null)).value()
                    sql("UPDATE libraryEntryEntity SET knownChapterCount = 3, newChapterCount = 1 WHERE mangaId = 'rising'")
                    sql("UPDATE libraryEntryEntity SET knownChapterCount = 3 WHERE mangaId IN ('same', 'timeOnly', 'olderTime')")
                    sql("UPDATE libraryEntryEntity SET knownChapterCount = 6 WHERE mangaId = 'falling'")
                    sql("UPDATE libraryEntryEntity SET latestChapterAtEpochMillis = 50 WHERE mangaId IN ('timeOnly', 'olderTime')")
                }
                val observations =
                    listOf(
                        seen(SeriesRef("ext", "baseline"), 4, latest = 20L),
                        seen(SeriesRef("ext", "rising"), 7, latest = 90L),
                        seen(SeriesRef("ext", "same"), 3),
                        seen(SeriesRef("ext", "falling"), 2),
                        seen(SeriesRef("ext", "timeOnly"), 3, latest = 80L),
                        seen(SeriesRef("ext", "olderTime"), 3, latest = 10L),
                    )

                fun state() =
                    titles.associateWith { id ->
                        val stored = row(SeriesRef("ext", id))
                        Triple(stored.knownChapterCount, stored.newChapterCount, stored.latestChapterAtEpochMillis)
                    }

                seed()
                for (one in observations) library.applyObservations(listOf(one), 1L)
                val oneByOne = state()
                seed()
                val batch = library.applyObservations(observations, 1L).value()

                assertEquals(oneByOne, state())
                assertEquals(Triple(4L, 0L, 20L), oneByOne.getValue("baseline"))
                assertEquals(Triple(7L, 5L, 90L), oneByOne.getValue("rising"))
                assertEquals(Triple(6L, 0L, 0L), oneByOne.getValue("falling"))
                assertEquals(Triple(3L, 0L, 80L), oneByOne.getValue("timeOnly"))
                assertEquals(Triple(3L, 0L, 50L), oneByOne.getValue("olderTime"))
                assertEquals(listOf("rising"), batch.arrivals.map { it.series.mangaId })
                assertEquals(3, batch.changedTitles)
            }
        }

    @Test
    fun `each arrival is reported once in the order of the batch and never a baseline`() =
        runTest {
            withEnv {
                library.add(testNewEntry("baseline", known = null))
                library.add(testNewEntry("rising", known = 3))
                library.add(testNewEntry("rising2", known = 1))

                val result =
                    library
                        .applyObservations(
                            listOf(
                                seen(SeriesRef("ext", "rising2"), 2),
                                seen(SeriesRef("ext", "baseline"), 9),
                                seen(SeriesRef("ext", "rising"), 7),
                            ),
                            1L,
                        ).value()

                assertEquals(listOf("rising2" to 1, "rising" to 4), result.arrivals.map { it.series.mangaId to it.delta })
            }
        }

    @Test
    fun `an empty batch writes nothing`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", known = 3))
                val ticks = db.watchLibraryTables()
                val before = ticks()

                val result = library.applyObservations(emptyList(), 5L).value()

                assertTrue(result.arrivals.isEmpty())
                assertEquals(0, result.changedTitles)
                assertEquals(before, ticks())
            }
        }

    @Test
    fun `a whole batch is one transaction and one notification`() =
        runTest {
            withEnv {
                for (index in 0 until 10) library.add(testNewEntry("m$index", known = 2))
                val ticks = db.watchLibraryTables()
                val before = ticks()

                val result =
                    library
                        .applyObservations((0 until 10).map { seen(SeriesRef("ext", "m$it"), 5, latest = 100L + it) }, 9L)
                        .value()

                assertEquals(1, ticks() - before)
                assertEquals(10, result.arrivals.size)
                assertEquals(10, result.changedTitles)
                for (index in 0 until 10) {
                    val stored = row(SeriesRef("ext", "m$index"))
                    assertEquals(5L, stored.knownChapterCount)
                    assertEquals(3L, stored.newChapterCount)
                }
            }
        }

    @Test
    fun `three hundred observations in one transaction fit their budget`() =
        runTest {
            withEnv {
                for (index in 0 until 300) library.add(testNewEntry("m$index", known = 10))
                val batch =
                    (0 until 300).map {
                        seen(SeriesRef("ext", "m$it"), 12, latest = 1_000L + it, estimate = estimate(next = it.toLong() + 1))
                    }
                val ticks = db.watchLibraryTables()
                val before = ticks()

                val start = TimeSource.Monotonic.markNow()
                val result = library.applyObservations(batch, 5L).value()
                val took = start.elapsedNow()

                assertEquals(300, result.arrivals.size)
                assertEquals(1, ticks() - before)
                assertTrue(took <= scaledBudget(250.milliseconds), "took $took")
            }
        }

    @Test
    fun `marking titles checked sets only the time of the check`() =
        runTest {
            withEnv(startAt = 100L) {
                library.add(testNewEntry("a", known = 4))
                library.add(testNewEntry("b", known = 4))
                val before = library.get(a)
                clock.advanceTo(900L)

                library.markChecked(listOf(a, SeriesRef("ext", "gone")), 640L).value()

                assertEquals(before?.copy(lastCheckedAtEpochMillis = 640L), library.get(a))
                assertNull(library.get(b)?.lastCheckedAtEpochMillis)
            }
        }

    @Test
    fun `viewing the chapter list clears the new chapters and raises the total`() =
        runTest {
            withEnv(startAt = 100L) {
                library.add(testNewEntry("a", known = 10))
                sql("UPDATE libraryEntryEntity SET newChapterCount = 4")
                clock.advanceTo(900L)

                library.noteViewed(a, 12).value()

                val read = library.get(a)
                assertEquals(0, read?.newChapterCount)
                assertEquals(12, read?.knownChapterCount)
                assertEquals(12L, row(a).unreadCount)
                assertEquals(100L, read?.updatedAtEpochMillis)
            }
        }

    @Test
    fun `viewing a list that is not longer only clears the new chapters`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", known = 10))
                sql("UPDATE libraryEntryEntity SET newChapterCount = 4")

                library.noteViewed(a, 8).value()

                assertEquals(0, library.get(a)?.newChapterCount)
                assertEquals(10, library.get(a)?.knownChapterCount)
            }
        }

    @Test
    fun `viewing the list of a title with no total sets the baseline and reports no arrival`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", known = null))

                library.noteViewed(a, 25).value()

                assertEquals(25, library.get(a)?.knownChapterCount)
                assertEquals(0, library.get(a)?.newChapterCount)
            }
        }

    @Test
    fun `viewing the list of a title that is not saved writes nothing`() =
        runTest {
            withEnv {
                val ticks = db.watchLibraryTables()

                library.noteViewed(a, 25).value()

                assertEquals(0, ticks())
                assertNull(library.get(a))
            }
        }

    @Test
    fun `clearing every new chapter count counts the titles that had one and leaves the unread counts`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", known = 10))
                library.add(testNewEntry("b", known = 10))
                library.add(testNewEntry("c", known = 10))
                sql("UPDATE libraryEntryEntity SET newChapterCount = 4 WHERE mangaId <> 'c'")

                assertEquals(2, library.clearAllNewChapters().value())

                assertEquals(0, library.get(a)?.newChapterCount)
                assertEquals(0, library.get(SeriesRef("ext", "b"))?.newChapterCount)
                assertEquals(10L, row(a).unreadCount)
                assertEquals(0, library.clearAllNewChapters().value())
            }
        }

    @Test
    fun `clearing with no new chapters anywhere writes nothing`() =
        runTest {
            withEnv {
                library.add(testNewEntry("a", known = 10))
                val ticks = db.watchLibraryTables()

                library.clearAllNewChapters().value()

                assertEquals(0, ticks())
            }
        }
}
