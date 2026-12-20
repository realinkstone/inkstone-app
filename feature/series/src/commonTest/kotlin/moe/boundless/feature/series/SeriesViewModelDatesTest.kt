package moe.boundless.feature.series

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterDates
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.preferences.ChapterListSettings
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Release dates a source sends after the list, a round at a time (design section 5.6). */
class SeriesViewModelDatesTest {
    private val oldestFirst = ChapterListSettings(newestFirst = false)

    // Inkstone has no signed out floor, so a reader who hides mature titles is the strict case here.
    private val hideMature = ContentRules(ContentSettings(matureAction = ContentAction.Hide))

    private fun SeriesFixture.times(): List<Long?> = state.chapters.rows.map { it.timeEpochMillis }

    @Test
    fun `dates arrive in rounds and merge into the rows`() =
        runSeriesTest(
            chapters = chaptersOf(4),
            settings = oldestFirst,
            prepare = {
                dateBatches.add(Outcome.Success(ChapterDates(mapOf("c1" to 100L, "c2" to 200L), done = false)))
                dateBatches.add(Outcome.Success(ChapterDates(mapOf("c3" to 300L), done = true)))
            },
        ) {
            assertEquals(listOf(100L, 200L, 300L, null), times())
            assertFalse(state.chapters.isFillingDates)
            assertTrue(fake.dateBatches.isEmpty())
        }

    @Test
    fun `the page says dates are being filled while a round waits`() {
        val gate = CompletableDeferred<Unit>()
        lateinit var client: DatesGateClient
        runSeriesTest(
            chapters = chaptersOf(2),
            settings = oldestFirst,
            wrap = {
                DatesGateClient(it) {
                    gate.await()
                    Outcome.Success(ChapterDates(mapOf("c2" to 20L), done = true))
                }.also { made -> client = made }
            },
        ) {
            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals(2, state.chapters.rows.size)
            assertTrue(state.chapters.isFillingDates)
            assertEquals(1, client.dateCalls)

            gate.complete(Unit)
            settle()

            assertFalse(state.chapters.isFillingDates)
            assertEquals(listOf(null, 20L), times())
        }
    }

    @Test
    fun `a source with no dates ends the rounds at the first call`() {
        lateinit var client: DatesGateClient
        runSeriesTest(wrap = { DatesGateClient(it) { Outcome.Success(null) }.also { made -> client = made } }) {
            assertEquals(1, client.dateCalls)
            assertFalse(state.chapters.isFillingDates)
        }
    }

    @Test
    fun `a failed round stops the rounds without a word`() =
        runSeriesTest(
            chapters = chaptersOf(3),
            settings = oldestFirst,
            prepare = {
                dateBatches.add(Outcome.Success(ChapterDates(mapOf("c1" to 1L), done = false)))
                dateBatches.add(Outcome.Failure(AppError.Network("offline")))
                dateBatches.add(Outcome.Success(ChapterDates(mapOf("c2" to 2L), done = true)))
            },
        ) {
            assertEquals(listOf(1L, null, null), times())
            assertEquals(1, fake.dateBatches.size)
            assertNull(state.message)
            assertNull(state.error)
            assertNull(state.chapters.error)
            assertFalse(state.chapters.isFillingDates)
        }

    @Test
    fun `at most eighty rounds are made for a list`() =
        runSeriesTest(
            prepare = { repeat(100) { dateBatches.add(Outcome.Success(ChapterDates(emptyMap(), done = false))) } },
        ) {
            assertEquals(20, fake.dateBatches.size)
            assertFalse(state.chapters.isFillingDates)
        }

    @Test
    fun `the rounds stop at the batch that says it is done`() =
        runSeriesTest(
            prepare = {
                dateBatches.add(Outcome.Success(ChapterDates(mapOf("c1" to 1L), done = true)))
                dateBatches.add(Outcome.Success(ChapterDates(mapOf("c2" to 2L), done = true)))
            },
        ) {
            assertEquals(1, fake.dateBatches.size)
        }

    @Test
    fun `leaving the screen stops the rounds`() {
        val gate = CompletableDeferred<Unit>()
        lateinit var client: DatesGateClient
        runSeriesTest(
            wrap = {
                DatesGateClient(it) {
                    gate.await()
                    Outcome.Success(ChapterDates(mapOf("c1" to 1L), done = false))
                }.also { made -> client = made }
            },
        ) {
            assertEquals(1, client.dateCalls)

            leave()
            gate.complete(Unit)
            settle()

            assertEquals(1, client.dateCalls)
        }
    }

    @Test
    fun `a refreshed list keeps the dates an earlier copy had`() =
        runSeriesTest(
            chapters = chaptersOf(3),
            settings = oldestFirst,
            prepare = { dateBatches.add(Outcome.Success(ChapterDates(mapOf("c1" to 100L), done = true))) },
        ) {
            assertEquals(listOf(100L, null, null), times())

            send(SeriesEvent.Refresh)

            assertEquals(listOf(100L, null, null), times())
        }

    @Test
    fun `a refreshed list that brings its own date keeps that one`() {
        var chapters = chaptersOf(2)
        runSeriesTest(
            settings = oldestFirst,
            prepare = {
                chaptersHandler = { Outcome.Success(chapters) }
                dateBatches.add(Outcome.Success(ChapterDates(mapOf("c1" to 100L), done = true)))
            },
        ) {
            chapters = listOf(testChapter(id = "c1", name = "Chapter 1", number = 1.0, timeEpochMillis = 555L), chapters[1])

            send(SeriesEvent.Refresh)

            assertEquals(listOf(555L, null), times())
        }
    }

    @Test
    fun `a refresh asks the source for dates again`() =
        runSeriesTest(
            chapters = chaptersOf(3),
            settings = oldestFirst,
            prepare = { dateBatches.add(Outcome.Success(ChapterDates(mapOf("c1" to 100L), done = true))) },
        ) {
            fake.dateBatches.add(Outcome.Success(ChapterDates(mapOf("c2" to 200L), done = true)))

            send(SeriesEvent.Refresh)

            assertEquals(listOf(100L, 200L, null), times())
            assertTrue(fake.dateBatches.isEmpty())
        }

    @Test
    fun `a date for a chapter the list does not hold changes nothing`() =
        runSeriesTest(
            chapters = chaptersOf(2),
            prepare = { dateBatches.add(Outcome.Success(ChapterDates(mapOf("elsewhere" to 9L), done = true))) },
        ) {
            assertEquals(listOf<Long?>(null, null), times())
        }

    @Test
    fun `a failed chapter list asks for no dates`() {
        lateinit var client: DatesGateClient
        runSeriesTest(
            prepare = { chaptersHandler = { Outcome.Failure(AppError.Network("offline")) } },
            wrap = { DatesGateClient(it) { Outcome.Success(null) }.also { made -> client = made } },
        ) {
            assertEquals(0, client.dateCalls)
        }
    }

    @Test
    fun `a failed page asks for no dates`() {
        lateinit var client: DatesGateClient
        runSeriesTest(
            prepare = { detailsHandler = { Outcome.Failure(AppError.Network("offline")) } },
            wrap = { DatesGateClient(it) { Outcome.Success(null) }.also { made -> client = made } },
        ) {
            assertEquals(0, client.dateCalls)
        }
    }

    @Test
    fun `a blocked page asks for no dates`() {
        lateinit var client: DatesGateClient
        runSeriesTest(
            details = testManga(mangaId = MANGA_ID, contentRating = ContentRating.Mature),
            rules = hideMature,
            wrap = { DatesGateClient(it) { Outcome.Success(null) }.also { made -> client = made } },
        ) {
            assertEquals(0, client.dateCalls)
        }
    }

    @Test
    fun `a title that is shown again after being blocked gets its dates`() {
        lateinit var client: DatesGateClient
        runSeriesTest(
            details = testManga(mangaId = MANGA_ID, contentRating = ContentRating.Mature),
            rules = hideMature,
            chapters = chaptersOf(2),
            settings = oldestFirst,
            wrap = { DatesGateClient(it) { Outcome.Success(ChapterDates(mapOf("c1" to 5L), done = true)) }.also { made -> client = made } },
        ) {
            assertEquals(0, client.dateCalls)

            content.set(ContentRules(signedIn = true))
            settle()

            assertEquals(1, client.dateCalls)
            assertEquals(listOf(5L, null), times())
        }
    }
}
