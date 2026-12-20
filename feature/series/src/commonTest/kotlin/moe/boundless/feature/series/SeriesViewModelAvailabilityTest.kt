package moe.boundless.feature.series

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Whether the source can be opened, and what the installed list may and may not change (design section 5.5). */
class SeriesViewModelAvailabilityTest {
    private val unlocked = ContentRules(ContentSettings(unrestrictedUnlocked = true), signedIn = true)

    // Inkstone opens restricted content by default, so the lock is only built on purpose here.
    private val locked = ContentRules(ContentSettings(unrestrictedUnlocked = false))

    private fun SeriesFixture.assertNoRequest() {
        assertTrue(fake.detailsCalls.isEmpty())
        assertTrue(fake.chaptersCalls.isEmpty())
        assertTrue(runtime.requested.isEmpty())
    }

    @Test
    fun `a source that is not installed makes the page unavailable and sends no request`() =
        runSeriesTest(sources = emptyList()) {
            assertEquals(SeriesPhase.SourceUnavailable, state.phase)
            assertNull(state.header)
            assertNull(state.error)
            assertNoRequest()
        }

    @Test
    fun `a disabled source makes the page unavailable and sends no request`() =
        runSeriesTest(sources = listOf(testInstalled(id = SOURCE_ID, enabled = false))) {
            assertEquals(SeriesPhase.SourceUnavailable, state.phase)
            assertNoRequest()
        }

    @Test
    fun `a restricted source is unavailable while restricted content is locked`() =
        runSeriesTest(sources = listOf(testInstalled(id = SOURCE_ID, rating = SourceContentRating.Restricted)), rules = locked) {
            assertEquals(SeriesPhase.SourceUnavailable, state.phase)
            assertNoRequest()
        }

    @Test
    fun `a source the reader raised to restricted is unavailable while locked`() =
        runSeriesTest(sources = listOf(testInstalled(id = SOURCE_ID, ratingOverride = SourceContentRating.Restricted)), rules = locked) {
            assertEquals(SeriesPhase.SourceUnavailable, state.phase)
            assertNoRequest()
        }

    @Test
    fun `a restricted source opens by default`() =
        runSeriesTest(sources = listOf(testInstalled(id = SOURCE_ID, rating = SourceContentRating.Restricted))) {
            assertEquals(SeriesPhase.Ready, state.phase)
        }

    @Test
    fun `a restricted source opens once restricted content is unlocked`() =
        runSeriesTest(sources = listOf(testInstalled(id = SOURCE_ID, rating = SourceContentRating.Restricted)), rules = unlocked) {
            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals(listOf(MANGA_ID), fake.detailsCalls)
        }

    @Test
    fun `an unavailable page ends its span`() =
        runSeriesTest(sources = emptyList()) {
            assertEquals(listOf("begin screen.series.load", "end screen.series.load"), tracer.events)
        }

    @Test
    fun `a source installed later opens the page`() =
        runSeriesTest(sources = emptyList()) {
            installed.add(testInstalled(id = SOURCE_ID))
            settle()

            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals(30, state.chapters.rows.size)
            assertEquals(listOf(MANGA_ID), fake.detailsCalls)
        }

    @Test
    fun `removing the source empties the page`() =
        runSeriesTest {
            installed.remove(SOURCE_ID)
            settle()

            assertEquals(SeriesPhase.SourceUnavailable, state.phase)
            assertNull(state.header)
            assertTrue(state.chapters.rows.isEmpty())
            assertNull(state.resume)
        }

    @Test
    fun `disabling the source closes the page and enabling it loads again`() =
        runSeriesTest {
            installed.setEnabled(SOURCE_ID, false)
            settle()
            assertEquals(SeriesPhase.SourceUnavailable, state.phase)

            installed.setEnabled(SOURCE_ID, true)
            settle()

            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals(2, fake.detailsCalls.size)
            assertEquals(2, fake.chaptersCalls.size)
            assertEquals(30, state.chapters.rows.size)
        }

    @Test
    fun `locking restricted content closes an open page`() =
        runSeriesTest(sources = listOf(testInstalled(id = SOURCE_ID, rating = SourceContentRating.Restricted)), rules = unlocked) {
            assertEquals(SeriesPhase.Ready, state.phase)

            content.set(locked)
            settle()

            assertEquals(SeriesPhase.SourceUnavailable, state.phase)
            assertNull(state.header)
        }

    @Test
    fun `a load that was stopped by the page closing never shows its answer`() {
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        runSeriesTest(
            prepare = {
                detailsHandler = {
                    calls += 1
                    if (calls == 1) {
                        gate.await()
                        Outcome.Success(testManga(mangaId = MANGA_ID, title = "Old"))
                    } else {
                        Outcome.Success(testManga(mangaId = MANGA_ID, title = "New"))
                    }
                }
            },
        ) {
            installed.setEnabled(SOURCE_ID, false)
            settle()
            installed.setEnabled(SOURCE_ID, true)
            settle()
            assertEquals("New", state.header?.title)

            gate.complete(Unit)
            settle()

            assertEquals("New", state.header?.title)
            assertEquals(2, calls)
        }
    }

    // The installed list also emits on a pin, a version, a setting and a move.

    @Test
    fun `a pin of the source reloads nothing and leaves the page as it was`() =
        runSeriesTest {
            val before = state

            installed.setPinned(SOURCE_ID, true)
            settle()

            assertSame(before, state)
            assertEquals(1, fake.detailsCalls.size)
            assertEquals(1, fake.chaptersCalls.size)
        }

    @Test
    fun `a new version reloads nothing and keeps the chapter list`() =
        runSeriesTest {
            val before = state

            installed.add(testInstalled(id = SOURCE_ID, version = "2.0.0"))
            settle()

            assertSame(before.chapters, state.chapters)
            assertEquals(1, fake.detailsCalls.size)
            assertEquals(1, fake.chaptersCalls.size)
        }

    @Test
    fun `a switch the page does not read changes nothing at all`() =
        runSeriesTest {
            val before = state

            installed.setAlwaysIncognito(SOURCE_ID, true)
            installed.setAllowAllHosts(SOURCE_ID, true)
            installed.toggleFeedPinned(SOURCE_ID, "feed")
            settle()

            assertSame(before, state)
            assertEquals(1, fake.detailsCalls.size)
        }

    @Test
    fun `a move in the installed list changes nothing`() =
        runSeriesTest(sources = listOf(testInstalled(id = "other"), testInstalled(id = SOURCE_ID))) {
            val before = state

            installed.setOrder(listOf(SOURCE_ID, "other"))
            settle()

            assertSame(before, state)
            assertEquals(1, fake.detailsCalls.size)
        }

    @Test
    fun `a new name shows on the header without a request`() =
        runSeriesTest {
            val before = state

            installed.add(testInstalled(id = SOURCE_ID, name = "Renamed"))
            settle()

            assertEquals("Renamed", state.header?.sourceName)
            assertSame(before.chapters, state.chapters)
            assertEquals(1, fake.detailsCalls.size)
            assertEquals(1, fake.chaptersCalls.size)
        }

    @Test
    fun `a source that becomes a novel lists its chapters in the source order without a request`() =
        runSeriesTest(chapters = chaptersOf(3).sortedByDescending { it.number }) {
            assertEquals(listOf("c3", "c2", "c1"), rowIds)
            send(SeriesEvent.SetSort(ChapterSort.OldestFirst))
            assertEquals(listOf("c1", "c2", "c3"), rowIds)

            installed.add(testInstalled(id = SOURCE_ID, medium = SourceMedium.Novel))
            settle()

            assertEquals(listOf("c3", "c2", "c1"), rowIds)
            assertEquals(false, state.chapters.canSort)
            assertEquals(1, fake.chaptersCalls.size)
        }

    // The rating floor

    @Test
    fun `a new rating floor applies the rules to the details already held without a request`() =
        runSeriesTest(rules = ContentRules(signedIn = true)) {
            assertEquals(false, state.header?.coverBlurred)

            installed.setRatingOverride(SOURCE_ID, SourceContentRating.Mature)
            settle()

            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals(true, state.header?.coverBlurred)
            assertEquals(30, state.chapters.rows.size)
            assertEquals(1, fake.detailsCalls.size)
            assertEquals(1, fake.chaptersCalls.size)

            installed.setRatingOverride(SOURCE_ID, null)
            settle()

            assertEquals(false, state.header?.coverBlurred)
            assertEquals(1, fake.detailsCalls.size)
        }

    @Test
    fun `a rating floor that hides every title blocks the page and lifting it brings the page back`() =
        runSeriesTest(rules = ContentRules(ContentSettings(matureAction = ContentAction.Hide))) {
            installed.setRatingOverride(SOURCE_ID, SourceContentRating.Mature)
            settle()

            assertEquals(SeriesPhase.Blocked, state.phase)
            assertNull(state.header)
            assertTrue(state.chapters.rows.isEmpty())
            assertEquals(1, fake.detailsCalls.size)

            installed.setRatingOverride(SOURCE_ID, null)
            settle()

            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals("A Series", state.header?.title)
            assertEquals(30, state.chapters.rows.size)
            assertEquals(1, fake.detailsCalls.size)
            assertEquals(1, fake.chaptersCalls.size)
        }

    @Test
    fun `a setting that changes what a title does applies without a request`() =
        runSeriesTest(details = testManga(mangaId = MANGA_ID, contentRating = ContentRating.Unknown)) {
            content.set(ContentRules(ContentSettings(unknownAction = ContentAction.Blur)))
            settle()

            assertEquals(true, state.header?.coverBlurred)
            assertEquals(1, fake.detailsCalls.size)
        }
}
