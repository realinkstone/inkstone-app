package moe.boundless.feature.series.library

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.NewLibraryEntry
import moe.boundless.core.preferences.ChapterListSettings
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.data.testing.testNewEntry
import moe.boundless.feature.series.MANGA_ID
import moe.boundless.feature.series.SERIES
import moe.boundless.feature.series.SOURCE_ID
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesLibraryState
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.holdChaptersUntil
import moe.boundless.feature.series.holdDetailsUntil
import moe.boundless.feature.series.runSeriesTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The heart of the series page: save, remove, the busy flag and the failures (design section 5.4). */
class SeriesSaveTest {
    private val full =
        testManga(
            mangaId = MANGA_ID,
            title = "A Series",
            image = "https://cdn.example.com/cover.jpg",
            headers = mapOf("Referer" to "https://example.com"),
            tags = listOf("Action", "Drama"),
            status = "Ongoing",
            contentRating = ContentRating.Unknown,
            medium = SourceMedium.Comics,
        )

    private val stored = AppError.Storage("The library could not be saved.")

    // Following the library

    @Test
    fun `a title that is not saved shows an empty heart`() =
        runSeriesTest {
            assertEquals(SeriesLibraryState(inLibrary = false, isBusy = false), state.library)
        }

    @Test
    fun `a saved title shows a full heart`() =
        runSeriesTest(settle = false) {
            library.seed(testNewEntry(mangaId = MANGA_ID, sourceId = SOURCE_ID))
            settle()

            assertEquals(SeriesLibraryState(inLibrary = true, isBusy = false), state.library)
        }

    @Test
    fun `the heart follows the library while the page is open`() =
        runSeriesTest {
            library.seed(testNewEntry(mangaId = MANGA_ID, sourceId = SOURCE_ID))
            settle()
            assertTrue(state.library.inLibrary)

            library.remove(listOf(SERIES))
            settle()
            assertFalse(state.library.inLibrary)
        }

    // Saving

    @Test
    fun `saving stores the title from the details the page holds`() =
        runSeriesTest(details = full, sources = listOf(testInstalled(id = SOURCE_ID, name = "Source Name"))) {
            send(SeriesEvent.ToggleLibrary)

            val expected =
                NewLibraryEntry(
                    series = SERIES,
                    sourceLabel = "Source Name",
                    title = "A Series",
                    subtitle = "Ongoing",
                    coverUrl = "https://cdn.example.com/cover.jpg",
                    imageHeaders = mapOf("Referer" to "https://example.com"),
                    genres = listOf("Action", "Drama"),
                    contentRating = ContentRating.Unknown,
                    status = "Ongoing",
                    medium = SourceMedium.Comics,
                    knownChapterCount = 30,
                )
            assertEquals(listOf(expected), libraryCalls.added)
            assertNotNull(library.get(SERIES))
            assertEquals(SeriesLibraryState(inLibrary = true, isBusy = false), state.library)
            assertNull(state.message)
        }

    @Test
    fun `a source that sent only the completed flag saves the title as Completed`() =
        runSeriesTest(details = testManga(mangaId = MANGA_ID, completed = true, status = null)) {
            send(SeriesEvent.ToggleLibrary)

            assertEquals("Completed", libraryCalls.added.single().status)
            assertEquals("Completed", libraryCalls.added.single().subtitle)
        }

    @Test
    fun `the status text wins over the completed flag`() =
        runSeriesTest(details = testManga(mangaId = MANGA_ID, completed = true, status = "Hiatus")) {
            send(SeriesEvent.ToggleLibrary)

            assertEquals("Hiatus", libraryCalls.added.single().status)
        }

    @Test
    fun `a title with no medium takes the one of its source`() =
        runSeriesTest(
            details = testManga(mangaId = MANGA_ID, medium = null),
            sources = listOf(testInstalled(id = SOURCE_ID, medium = SourceMedium.Novel)),
        ) {
            send(SeriesEvent.ToggleLibrary)

            assertEquals(SourceMedium.Novel, libraryCalls.added.single().medium)
        }

    @Test
    fun `a medium of the title wins over the one of its source`() =
        runSeriesTest(
            details = testManga(mangaId = MANGA_ID, medium = SourceMedium.Comics),
            sources = listOf(testInstalled(id = SOURCE_ID, medium = SourceMedium.Both)),
        ) {
            send(SeriesEvent.ToggleLibrary)

            assertEquals(SourceMedium.Comics, libraryCalls.added.single().medium)
        }

    @Test
    fun `a save with a chapter filter on stores the total the source listed`() =
        runSeriesTest {
            send(SeriesEvent.SearchChapters("12"))
            assertEquals(1, state.chapters.rows.size)

            send(SeriesEvent.ToggleLibrary)

            assertEquals(30, libraryCalls.added.single().knownChapterCount)
        }

    @Test
    fun `a save with merge duplicates on stores the total before the merge`() {
        val repeated =
            listOf(
                testChapter(id = "a1", number = 1.0),
                testChapter(id = "a2", number = 2.0),
                testChapter(id = "b2", number = 2.0),
                testChapter(id = "a3", number = 3.0),
            )
        runSeriesTest(chapters = repeated, settings = ChapterListSettings(mergeDuplicates = true)) {
            assertEquals(3, state.chapters.rows.size)

            send(SeriesEvent.ToggleLibrary)

            assertEquals(4, libraryCalls.added.single().knownChapterCount)
        }
    }

    @Test
    fun `a save counts a source that repeats a chapter id once`() {
        val repeated =
            listOf(testChapter(id = "c1", number = 1.0), testChapter(id = "c1", number = 1.0), testChapter(id = "c2", number = 2.0))
        runSeriesTest(chapters = repeated) {
            send(SeriesEvent.ToggleLibrary)

            assertEquals(2, libraryCalls.added.single().knownChapterCount)
        }
    }

    @Test
    fun `a save before the chapter list arrived stores no total`() {
        val gate = CompletableDeferred<Unit>()
        runSeriesTest(prepare = { holdChaptersUntil(gate) }) {
            assertEquals(SeriesPhase.Ready, state.phase)

            send(SeriesEvent.ToggleLibrary)

            assertNull(libraryCalls.added.single().knownChapterCount)
            gate.complete(Unit)
        }
    }

    @Test
    fun `a save of a list with no chapters stores a total of none`() =
        runSeriesTest(chapters = emptyList<SourceChapter>()) {
            send(SeriesEvent.ToggleLibrary)

            assertEquals(0, libraryCalls.added.single().knownChapterCount)
        }

    @Test
    fun `saving files the title on no shelf`() =
        runSeriesTest {
            send(SeriesEvent.ToggleLibrary)

            assertEquals(emptySet(), libraryCalls.added.single().categoryIds)
        }

    // Removing

    @Test
    fun `tapping a saved heart removes the title at once`() =
        runSeriesTest(settle = false) {
            library.seed(testNewEntry(mangaId = MANGA_ID, sourceId = SOURCE_ID))
            settle()

            send(SeriesEvent.ToggleLibrary)

            assertEquals(listOf(listOf(SERIES)), libraryCalls.removed)
            assertTrue(libraryCalls.added.isEmpty())
            assertNull(library.get(SERIES))
            assertEquals(SeriesLibraryState(inLibrary = false, isBusy = false), state.library)
        }

    @Test
    fun `a title can be saved again after it was removed`() =
        runSeriesTest {
            send(SeriesEvent.ToggleLibrary)
            send(SeriesEvent.ToggleLibrary)
            send(SeriesEvent.ToggleLibrary)

            assertEquals(2, libraryCalls.added.size)
            assertEquals(1, libraryCalls.removed.size)
            assertTrue(state.library.inLibrary)
        }

    // The busy flag

    @Test
    fun `a save in flight sets busy and ignores a second tap`() {
        val gate = CompletableDeferred<Unit>()
        runSeriesTest {
            libraryCalls.gate = gate

            send(SeriesEvent.ToggleLibrary)
            assertEquals(SeriesLibraryState(inLibrary = false, isBusy = true), state.library)
            assertEquals(1, libraryCalls.added.size)

            send(SeriesEvent.ToggleLibrary)
            assertEquals(1, libraryCalls.added.size)
            assertTrue(libraryCalls.removed.isEmpty())

            gate.complete(Unit)
            settle()

            assertEquals(SeriesLibraryState(inLibrary = true, isBusy = false), state.library)
            assertEquals(1, libraryCalls.added.size)
        }
    }

    @Test
    fun `a removal in flight sets busy and ignores a second tap`() {
        val gate = CompletableDeferred<Unit>()
        runSeriesTest(settle = false) {
            library.seed(testNewEntry(mangaId = MANGA_ID, sourceId = SOURCE_ID))
            settle()
            libraryCalls.gate = gate

            send(SeriesEvent.ToggleLibrary)
            assertEquals(SeriesLibraryState(inLibrary = true, isBusy = true), state.library)

            send(SeriesEvent.ToggleLibrary)
            assertEquals(1, libraryCalls.removed.size)

            gate.complete(Unit)
            settle()

            assertEquals(SeriesLibraryState(inLibrary = false, isBusy = false), state.library)
        }
    }

    @Test
    fun `leaving the screen while the save runs finishes it and publishes nothing`() {
        val gate = CompletableDeferred<Unit>()
        runSeriesTest {
            libraryCalls.gate = gate
            send(SeriesEvent.ToggleLibrary)
            val last = state

            leave()
            gate.complete(Unit)
            settle()

            assertNotNull(library.get(SERIES))
            assertEquals(last, state)
            assertTrue(state.library.isBusy)
        }
    }

    // Failures

    @Test
    fun `a failed save is a message and the heart stays empty`() =
        runSeriesTest {
            library.failWith = stored

            send(SeriesEvent.ToggleLibrary)

            assertEquals(SeriesLibraryState(inLibrary = false, isBusy = false), state.library)
            assertEquals("The library could not be saved.", state.message?.text)
            assertEquals(true, state.message?.isError)
            assertNull(library.get(SERIES))
        }

    @Test
    fun `a failed removal is a message and the heart stays full`() =
        runSeriesTest(settle = false) {
            library.seed(testNewEntry(mangaId = MANGA_ID, sourceId = SOURCE_ID))
            settle()
            library.failWith = stored

            send(SeriesEvent.ToggleLibrary)

            assertEquals(SeriesLibraryState(inLibrary = true, isBusy = false), state.library)
            assertEquals("The library could not be saved.", state.message?.text)
            assertNotNull(library.get(SERIES))
        }

    @Test
    fun `the heart works again after a failure`() =
        runSeriesTest {
            library.failWith = stored
            send(SeriesEvent.ToggleLibrary)
            val failure = assertNotNull(state.message)
            send(SeriesEvent.MessageShown(failure.id))
            library.failWith = null

            send(SeriesEvent.ToggleLibrary)

            assertTrue(state.library.inLibrary)
            assertNull(state.message)
        }

    // A title the page does not show

    @Test
    fun `a title the rules hide cannot be saved`() =
        runSeriesTest(
            details = testManga(mangaId = MANGA_ID, contentRating = ContentRating.Mature),
            rules = ContentRules(ContentSettings(matureAction = ContentAction.Hide)),
        ) {
            assertEquals(SeriesPhase.Blocked, state.phase)

            send(SeriesEvent.ToggleLibrary)

            assertTrue(libraryCalls.added.isEmpty())
            assertEquals(SeriesLibraryState(), state.library)
            assertNull(state.message)
        }

    @Test
    fun `a page that failed to load cannot save a title`() =
        runSeriesTest(prepare = { detailsHandler = { Outcome.Failure(AppError.Network("offline")) } }) {
            assertEquals(SeriesPhase.Failed, state.phase)

            send(SeriesEvent.ToggleLibrary)

            assertTrue(libraryCalls.added.isEmpty())
            assertEquals(SeriesLibraryState(), state.library)
        }

    @Test
    fun `a page whose source is gone cannot save a title`() =
        runSeriesTest(sources = emptyList()) {
            assertEquals(SeriesPhase.SourceUnavailable, state.phase)

            send(SeriesEvent.ToggleLibrary)

            assertTrue(libraryCalls.added.isEmpty())
        }

    @Test
    fun `a page still waiting for its details cannot save a title`() {
        val gate = CompletableDeferred<Unit>()
        runSeriesTest(prepare = { holdDetailsUntil(gate) }) {
            assertEquals(SeriesPhase.Loading, state.phase)

            send(SeriesEvent.ToggleLibrary)

            assertTrue(libraryCalls.added.isEmpty())
            gate.complete(Unit)
        }
    }

    @Test
    fun `a saved title can be removed even when its source is gone`() =
        runSeriesTest(sources = emptyList(), settle = false) {
            library.seed(testNewEntry(mangaId = MANGA_ID, sourceId = SOURCE_ID))
            settle()
            assertEquals(SeriesPhase.SourceUnavailable, state.phase)
            assertTrue(state.library.inLibrary)

            send(SeriesEvent.ToggleLibrary)

            assertEquals(listOf(listOf(SERIES)), libraryCalls.removed)
            assertFalse(state.library.inLibrary)
        }

    @Test
    fun `a blurred title can be saved`() =
        runSeriesTest(
            details = testManga(mangaId = MANGA_ID, contentRating = ContentRating.Mature),
            rules = ContentRules(signedIn = true),
        ) {
            assertEquals(SeriesPhase.Ready, state.phase)

            send(SeriesEvent.ToggleLibrary)

            assertEquals(ContentRating.Mature, libraryCalls.added.single().contentRating)
            assertTrue(state.library.inLibrary)
        }

    @Test
    fun `a tag that repeats or is blank is saved once or not at all`() =
        runSeriesTest(details = testManga(mangaId = MANGA_ID, tags = listOf("Action", " ", "Action", "Drama"))) {
            send(SeriesEvent.ToggleLibrary)

            assertEquals(listOf("Action", "Drama"), libraryCalls.added.single().genres)
        }

    @Test
    fun `a blank cover is saved as none`() =
        runSeriesTest(details = testManga(mangaId = MANGA_ID, image = "  ")) {
            send(SeriesEvent.ToggleLibrary)

            assertNull(libraryCalls.added.single().coverUrl)
        }
}
