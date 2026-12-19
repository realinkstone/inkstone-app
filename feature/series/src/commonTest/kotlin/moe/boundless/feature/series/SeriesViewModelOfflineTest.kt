package moe.boundless.feature.series

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.downloads.DownloadTrigger
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.data.testing.testNewEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A source that cannot be reached must not leave a title with downloads a blank page: it shows the chapters saved on the device. */
class SeriesViewModelOfflineTest {
    private fun saved(
        id: String,
        label: String,
        status: DownloadStatus = DownloadStatus.Completed,
        cover: String? = null,
    ) = DownloadRecord(
        chapter = ChapterRef(SERIES, id),
        mangaTitle = "Saved Title",
        chapterLabel = label,
        coverUrl = cover,
        trigger = DownloadTrigger.Manual,
        status = status,
        pageCount = 10,
        downloadedPageCount = 10,
        completedAtEpochMillis = 1_000L,
    )

    private fun FakeSourceClient.unreachable() {
        detailsHandler = { Outcome.Failure(AppError.Network("Unable to resolve host")) }
        chaptersHandler = { Outcome.Failure(AppError.Network("Unable to resolve host")) }
    }

    @Test
    fun `a title with saved chapters opens from them when the source cannot be reached`() =
        runSeriesTest(settle = false, prepare = { unreachable() }, sources = listOf(testInstalled(id = SOURCE_ID, name = "Dex"))) {
            downloadStore.seed(saved("c10", "Chapter 10"))
            downloadStore.seed(saved("c2", "Chapter 2", cover = "https://cdn.example.com/cover.jpg"))
            downloadStore.seed(saved("c1", "Chapter 1"))
            settle()

            assertEquals(SeriesPhase.Ready, state.phase)
            assertNull(state.error)
            assertEquals("Saved Title", state.header?.title)
            assertEquals("https://cdn.example.com/cover.jpg", state.header?.cover?.url)
            assertEquals(setOf("c1", "c2", "c10"), rowIds.toSet())
            assertEquals(3, state.chapters.total)
            assertNull(state.chapters.error)
            assertEquals(3, state.downloadedCount)
            val notice = assertNotNull(state.message)
            assertEquals("Dex can't be reached. These are the chapters saved on this device.", notice.text)
            assertEquals(false, notice.isError)
        }

    @Test
    fun `the library's copy gives the header its genres and rating`() =
        runSeriesTest(settle = false, prepare = { unreachable() }) {
            library.seed(
                testNewEntry(mangaId = MANGA_ID, sourceId = SOURCE_ID, title = "Library Title", rating = ContentRating.Unknown)
                    .copy(genres = listOf("Action", "Drama"), coverUrl = "https://cdn.example.com/lib.jpg", status = "ongoing"),
            )
            downloadStore.seed(saved("c1", "Chapter 1"))
            settle()

            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals("Library Title", state.header?.title)
            assertEquals(listOf("Action", "Drama"), state.header?.tags)
            assertEquals(ContentRating.Unknown, state.header?.rating)
            assertEquals("https://cdn.example.com/lib.jpg", state.header?.cover?.url)
        }

    @Test
    fun `a title the update check kept the chapters of opens offline under its library header`() =
        runSeriesTest(settle = false, prepare = {
            unreachable()
            keptChapters = chaptersOf(4)
        }) {
            library.seed(
                testNewEntry(mangaId = MANGA_ID, sourceId = SOURCE_ID, title = "Library Title", rating = ContentRating.Unknown)
                    .copy(genres = listOf("Action")),
            )
            settle()

            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals("Library Title", state.header?.title)
            assertEquals(listOf("Action"), state.header?.tags)
            assertEquals(4, state.chapters.total)
            assertNull(state.error)
            assertNull(state.message)
        }

    @Test
    fun `kept chapters take their header from the downloads when the library does not hold the title`() =
        runSeriesTest(settle = false, prepare = {
            unreachable()
            keptChapters = chaptersOf(4)
        }) {
            downloadStore.seed(saved("c1", "Chapter 1"))
            settle()

            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals("Saved Title", state.header?.title)
            assertEquals(4, state.chapters.total)
        }

    @Test
    fun `kept chapters with no header to go with them are not enough`() =
        runSeriesTest(settle = false, prepare = {
            unreachable()
            keptChapters = chaptersOf(4)
        }) {
            settle()

            assertEquals(SeriesPhase.Failed, state.phase)
            assertNotNull(state.error)
        }

    @Test
    fun `a title the library saves opens under its header though nothing was kept or downloaded`() =
        runSeriesTest(settle = false, prepare = { unreachable() }) {
            library.seed(testNewEntry(mangaId = MANGA_ID, sourceId = SOURCE_ID, title = "Library Title", rating = ContentRating.Unknown))
            settle()

            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals("Library Title", state.header?.title)
            assertNull(state.error)
            assertNotNull(state.chapters.error, "the chapter list says the source could not be asked")
            assertEquals(emptyList(), state.chapters.rows)

            fake.detailsHandler = { Outcome.Success(testManga(mangaId = MANGA_ID, title = "Live Title")) }
            fake.chaptersHandler = { Outcome.Success(chaptersOf(3)) }
            send(SeriesEvent.Retry)

            assertNull(state.chapters.error)
            assertEquals(3, state.chapters.total)
        }

    @Test
    fun `a title with nothing saved fails as it always did`() =
        runSeriesTest(settle = false, prepare = { unreachable() }) {
            downloadStore.seed(saved("c1", "Chapter 1", status = DownloadStatus.Downloading))
            settle()

            assertEquals(SeriesPhase.Failed, state.phase)
            assertNotNull(state.error)
            assertNull(state.message)
        }

    @Test
    fun `a source that gives the details and not the chapters shows the saved chapters under its own header`() =
        runSeriesTest(
            settle = false,
            details = testManga(mangaId = MANGA_ID, title = "Live Title"),
            prepare = { chaptersHandler = { Outcome.Failure(AppError.Network("Unable to resolve host")) } },
        ) {
            downloadStore.seed(saved("c1", "Chapter 1"))
            downloadStore.seed(saved("c2", "Chapter 2"))
            settle()

            assertEquals(SeriesPhase.Ready, state.phase)
            assertEquals("Live Title", state.header?.title)
            assertEquals(
                listOf("c1", "c2"),
                state.chapters.rows
                    .map { it.id }
                    .sorted(),
            )
            assertNull(state.chapters.error)
            assertNotNull(state.message)
        }

    @Test
    fun `the saved list is not told to the library and prunes no read mark`() =
        runSeriesTest(settle = false, prepare = { unreachable() }) {
            library.seed(testNewEntry(mangaId = MANGA_ID, sourceId = SOURCE_ID, known = 40))
            downloadStore.seed(saved("c1", "Chapter 1"))
            settle()

            assertEquals(SeriesPhase.Ready, state.phase)
            assertTrue(libraryCalls.viewed.isEmpty(), "40 known chapters were not cut to 1: ${libraryCalls.viewed}")
            assertTrue(
                readMarks.calls.none { it.startsWith("prune") },
                "the marks of the chapters that are not saved stay: ${readMarks.calls}",
            )
        }

    @Test
    fun `a refresh that reaches the source replaces the saved list with its own`() =
        runSeriesTest(settle = false, prepare = { unreachable() }, chapters = chaptersOf(30)) {
            downloadStore.seed(saved("c1", "Chapter 1"))
            settle()
            assertEquals(1, state.chapters.total)

            fake.detailsHandler = { Outcome.Success(testManga(mangaId = MANGA_ID, title = "Live Title")) }
            fake.chaptersHandler = { Outcome.Success(chaptersOf(30)) }
            send(SeriesEvent.Refresh)

            assertEquals("Live Title", state.header?.title)
            assertEquals(30, state.chapters.total)
        }
}
