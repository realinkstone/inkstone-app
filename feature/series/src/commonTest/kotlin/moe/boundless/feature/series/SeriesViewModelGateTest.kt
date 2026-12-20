package moe.boundless.feature.series

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterDates
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The content rules applied to the details of the title (design section 7). */
class SeriesViewModelGateTest {
    private val signedIn = ContentRules(signedIn = true)

    // Inkstone has no signed out floor, so a reader who hides mature titles is the strict case here.
    private val hideMature = ContentRules(ContentSettings(matureAction = ContentAction.Hide))
    private val mature = testManga(mangaId = MANGA_ID, title = "Mature One", contentRating = ContentRating.Mature)

    @Test
    fun `a hidden title is blocked and nothing fetched is shown`() =
        runSeriesTest(details = mature, rules = hideMature) {
            assertEquals(SeriesPhase.Blocked, state.phase)
            assertNull(state.header)
            assertNull(state.error)
            assertNull(state.resume)
            assertTrue(state.chapters.rows.isEmpty())
            assertEquals(0, state.chapters.total)
            assertEquals(listOf("begin screen.series.load", "end screen.series.load"), tracer.events)
        }

    @Test
    fun `a blocked page requested its chapters with the details and shows none of them`() =
        runSeriesTest(details = mature, rules = hideMature) {
            assertEquals(1, fake.detailsCalls.size)
            assertEquals(1, fake.chaptersCalls.size)
        }

    @Test
    fun `a mature title is blurred signed in or not`() =
        runSeriesTest(details = mature) {
            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals(true, state.header?.coverBlurred)
        }

    @Test
    fun `a mature title is blurred once the reader is signed in`() =
        runSeriesTest(details = mature, rules = signedIn) {
            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals(true, state.header?.coverBlurred)
            assertEquals(ContentRating.Mature, state.header?.rating)
            assertEquals("Mature One", state.header?.title)
        }

    @Test
    fun `revealing a blurred cover shows it for the rest of the screen`() =
        runSeriesTest(details = mature, rules = signedIn) {
            send(SeriesEvent.RevealCover)

            assertEquals(false, state.header?.coverBlurred)

            val revealed = state
            send(SeriesEvent.RevealCover)
            assertSame(revealed, state)

            send(SeriesEvent.Refresh)
            assertEquals(false, state.header?.coverBlurred)
        }

    @Test
    fun `revealing a cover that is not blurred changes nothing`() =
        runSeriesTest {
            val before = state

            send(SeriesEvent.RevealCover)

            assertSame(before, state)
            assertEquals(false, state.header?.coverBlurred)
        }

    @Test
    fun `a title with no rating is shown`() =
        runSeriesTest {
            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals(false, state.header?.coverBlurred)
        }

    @Test
    fun `the saved action for an unknown rating hides those titles`() =
        runSeriesTest(
            details = testManga(mangaId = MANGA_ID, contentRating = ContentRating.Unknown),
            rules = ContentRules(ContentSettings(unknownAction = ContentAction.Hide)),
        ) {
            assertEquals(SeriesPhase.Blocked, state.phase)
        }

    @Test
    fun `a restricted title follows the saved action once restricted content is unlocked`() =
        runSeriesTest(details = testManga(mangaId = MANGA_ID, contentRating = ContentRating.Restricted)) {
            assertEquals(SeriesPhase.Blocked, state.phase)

            content.unlockEverything(ContentSettings(restrictedAction = ContentAction.Blur))
            settle()

            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals(true, state.header?.coverBlurred)
            assertEquals(1, fake.detailsCalls.size)
        }

    @Test
    fun `a rule changed while the page is open applies at once and asks for nothing`() =
        runSeriesTest(details = mature, rules = signedIn) {
            assertEquals(true, state.header?.coverBlurred)

            content.set(ContentRules(ContentSettings(matureAction = ContentAction.Show), signedIn = true))
            settle()
            assertEquals(false, state.header?.coverBlurred)

            content.set(ContentRules(ContentSettings(matureAction = ContentAction.Hide), signedIn = true))
            settle()
            assertEquals(SeriesPhase.Blocked, state.phase)
            assertNull(state.header)
            assertTrue(state.chapters.rows.isEmpty())

            content.set(signedIn)
            settle()
            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals("Mature One", state.header?.title)
            assertEquals(30, state.chapters.rows.size)
            assertEquals(1, fake.detailsCalls.size)
            assertEquals(1, fake.chaptersCalls.size)
        }

    @Test
    fun `a page that was blocked keeps its list state when it shows again`() =
        runSeriesTest(details = mature, rules = signedIn) {
            val shown = state.chapters

            content.set(ContentRules(ContentSettings(matureAction = ContentAction.Hide), signedIn = true))
            settle()
            content.set(signedIn)
            settle()

            assertSame(shown, state.chapters)
        }

    @Test
    fun `a blocked page ignores open resume refresh and retry`() =
        runSeriesTest(details = mature, rules = hideMature) {
            send(SeriesEvent.OpenChapter("c1"))
            send(SeriesEvent.Resume)
            send(SeriesEvent.Refresh)
            send(SeriesEvent.Retry)

            assertEquals(SeriesPhase.Blocked, state.phase)
            assertNull(state.navRequest)
            assertEquals(0, cache.invalidations)
            assertEquals(1, fake.detailsCalls.size)
        }

    @Test
    fun `a title that becomes hidden on refresh is blocked`() {
        var rating: ContentRating? = null
        runSeriesTest(
            rules = hideMature,
            prepare = { detailsHandler = { Outcome.Success(testManga(mangaId = MANGA_ID, contentRating = rating)) } },
        ) {
            assertEquals(SeriesPhase.Ready, state.phase)

            rating = ContentRating.Mature
            send(SeriesEvent.Refresh)

            assertEquals(SeriesPhase.Blocked, state.phase)
            assertNull(state.header)
            assertTrue(state.chapters.rows.isEmpty())
            assertEquals(false, state.isRefreshing)
        }
    }

    @Test
    fun `a blocked page does not ask for release dates`() =
        runSeriesTest(details = mature, rules = hideMature, prepare = {
            dateBatches.add(Outcome.Success(ChapterDates(mapOf("c1" to 5L), done = true)))
        }) {
            assertEquals(1, fake.dateBatches.size)
        }
}
