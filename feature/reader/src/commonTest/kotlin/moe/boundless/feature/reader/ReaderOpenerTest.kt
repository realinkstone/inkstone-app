@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.reader

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.reader.ReaderChapterOptions
import moe.boundless.core.model.security.ParentalSettings
import moe.boundless.data.downloads.SavedTitle
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testHistoryRecord
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.feature.reader.open.OpenResult
import moe.boundless.feature.reader.open.ReaderOpener
import moe.boundless.feature.reader.platform.DownloadedPages
import moe.boundless.feature.reader.rules.ReaderKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The one route into the reader: source, rules, title, chapter list and where to start. */
class ReaderOpenerTest {
    private val options = ReaderChapterOptions()

    // Inkstone has no signed out floor, so a reader who hides mature titles is the strict case here.
    private val hideMature = ContentRules(ContentSettings(matureAction = ContentAction.Hide))

    private suspend fun ReaderFixture.open(
        id: String = "c2",
        options: ReaderChapterOptions = this@ReaderOpenerTest.options,
    ): OpenResult = opener.open(ChapterRef(SERIES, id), options)

    @Test
    fun `an installed source opens its chapter in the comic reader`() =
        runReaderTest {
            val result = assertIs<OpenResult.Ready>(open())

            assertEquals(ReaderKind.Comic, result.kind)
            assertEquals(1, result.index)
            assertEquals(5, result.list.chapters.size)
            assertEquals(0.0, result.start.fraction)
            assertEquals(listOf(MANGA), client.detailsCalls)
        }

    @Test
    fun `a novel title opens the novel reader`() =
        runReaderTest(details = testManga(MANGA, medium = SourceMedium.Novel)) {
            assertEquals(ReaderKind.Novel, assertIs<OpenResult.Ready>(open()).kind)
        }

    @Test
    fun `a source that is not installed is unavailable`() =
        runReaderTest {
            val result =
                opener.open(
                    ChapterRef(
                        moe.boundless.core.model
                            .SeriesRef("other", MANGA),
                        "c1",
                    ),
                    options,
                )

            assertEquals(OpenResult.SourceUnavailable, result)
        }

    @Test
    fun `a source that was switched off is unavailable`() =
        runReaderTest(source = testInstalled(SRC, enabled = false)) {
            assertEquals(OpenResult.SourceUnavailable, open())
        }

    @Test
    fun `a restricted source is unavailable while restricted content is locked`() =
        runReaderTest(
            source = testInstalled(SRC, rating = SourceContentRating.Restricted),
            // Inkstone opens restricted content by default, so the lock is built on purpose.
            rules = ContentRules(ContentSettings(unrestrictedUnlocked = false)),
        ) {
            assertEquals(OpenResult.SourceUnavailable, open())
        }

    @Test
    fun `a restricted source opens by default`() =
        runReaderTest(source = testInstalled(SRC, rating = SourceContentRating.Restricted)) {
            assertIs<OpenResult.Ready>(open())
        }

    @Test
    fun `a title the rules hide is blocked and its chapters are never asked for`() =
        runReaderTest(details = testManga(MANGA, contentRating = ContentRating.Mature), rules = hideMature) {
            assertEquals(OpenResult.Blocked, open())
            assertTrue(client.pagesCalls.isEmpty())
        }

    @Test
    fun `a mature title that is only blurred opens signed in or not`() {
        runReaderTest(details = testManga(MANGA, contentRating = ContentRating.Mature)) {
            assertIs<OpenResult.Ready>(open())
        }
        runReaderTest(
            details = testManga(MANGA, contentRating = ContentRating.Mature),
            rules = ContentRules(signedIn = true),
        ) {
            assertIs<OpenResult.Ready>(open())
        }
    }

    @Test
    fun `a chapter that is not listed is missing`() =
        runReaderTest {
            assertEquals(OpenResult.ChapterMissing, open("gone"))
        }

    @Test
    fun `an empty chapter list is a missing chapter`() =
        runReaderTest(chapters = emptyList()) {
            assertEquals(OpenResult.ChapterMissing, open())
        }

    @Test
    fun `a title that cannot be fetched fails with the source's error`() =
        runReaderTest(configure = { detailsHandler = { Outcome.Failure(FAILURE) } }) {
            assertEquals(OpenResult.Failed(FAILURE), open())
        }

    @Test
    fun `a chapter list that cannot be fetched fails`() =
        runReaderTest(configure = { chaptersHandler = { Outcome.Failure(FAILURE) } }) {
            assertEquals(OpenResult.Failed(FAILURE), open())
        }

    @Test
    fun `an engine that fails to load fails the open`() =
        runReaderTest {
            runtime.loadFailures[SRC] = FAILURE

            assertEquals(OpenResult.Failed(FAILURE), open())
        }

    @Test
    fun `a chapter in progress resumes where the reader stopped`() =
        runReaderTest {
            history.seed(testHistoryRecord(MANGA, SRC, "c2", progress = 0.45))

            assertEquals(0.45, assertIs<OpenResult.Ready>(open()).start.fraction)
        }

    @Test
    fun `a chapter read to the end opens again from the top`() =
        runReaderTest {
            history.seed(testHistoryRecord(MANGA, SRC, "c2", progress = 0.99))

            assertEquals(0.0, assertIs<OpenResult.Ready>(open()).start.fraction)
        }

    @Test
    fun `skip read drops read chapters from the list but keeps the one opened`() =
        runReaderTest {
            readMarks.set(SERIES, readState("c1", "c2"))
            val result = assertIs<OpenResult.Ready>(open("c2", ReaderChapterOptions(skipChaptersMarkedRead = true)))

            assertEquals(listOf("c2", "c3", "c4", "c5"), result.list.chapters.map { it.id })
            assertEquals(0, result.index)
        }

    @Test
    fun `a chapter the source re keyed is found by its number`() =
        runReaderTest(chapters = listOf(testChapter("n1", "Chapter 1", 1.0), testChapter("n2", "Chapter 2", 2.0))) {
            val result = opener.open(ChapterRef(SERIES, "n2"), options)

            assertEquals(1, assertIs<OpenResult.Ready>(result).index)
        }

    @Test
    fun `a saved chapter opens with the saved chapters when the source cannot be reached`() =
        runReaderTest(
            configure = {
                detailsHandler = { Outcome.Failure(AppError.Network("offline")) }
                chaptersHandler = { Outcome.Failure(AppError.Network("offline")) }
            },
        ) {
            val saved =
                SavedTitle(
                    "Saved Title",
                    listOf(testChapter("c1", number = 1.0), testChapter("c2", number = 2.0)),
                )
            val offline =
                ReaderOpener(
                    installed,
                    content,
                    runtime,
                    readMarks,
                    history,
                    object : DownloadedPages {
                        override suspend fun contentOf(chapter: ChapterRef) =
                            if (chapter.chapterId == "c2") ChapterContent(listOf("file:///a.img"), null, null) else null

                        override suspend fun savedTitle(series: SeriesRef) = saved
                    },
                )

            val result = assertIs<OpenResult.Ready>(offline.open(ChapterRef(SERIES, "c2"), options))
            assertEquals(2, result.list.chapters.size)
            assertEquals(1, result.index)
            assertEquals("Saved Title", result.details.title)

            val notSaved = offline.open(ChapterRef(SERIES, "c1"), options)
            assertIs<OpenResult.Failed>(notSaved)
        }

    @Test
    fun `a saved chapter opens from what is saved when the source does not answer in time`() =
        runReaderTest(
            configure = {
                detailsHandler = { awaitCancellation() }
                chaptersHandler = { awaitCancellation() }
            },
        ) {
            val saved = SavedTitle("Saved Title", listOf(testChapter("c1", number = 1.0), testChapter("c2", number = 2.0)))
            val offline =
                ReaderOpener(
                    installed,
                    content,
                    runtime,
                    readMarks,
                    history,
                    object : DownloadedPages {
                        override suspend fun contentOf(chapter: ChapterRef) = ChapterContent(listOf("file:///a.img"), null, null)

                        override suspend fun savedTitle(series: SeriesRef) = saved
                    },
                )

            val result = assertIs<OpenResult.Ready>(offline.open(ChapterRef(SERIES, "c2"), options))

            assertEquals(2, result.list.chapters.size)
            assertEquals("Saved Title", result.details.title)
            assertEquals(6_000L, dispatcher.scheduler.currentTime, "it waited for the source no longer than the limit")
        }

    @Test
    fun `a saved chapter takes the source's list when the source answers in time`() =
        runReaderTest {
            val offline =
                ReaderOpener(
                    installed,
                    content,
                    runtime,
                    readMarks,
                    history,
                    object : DownloadedPages {
                        override suspend fun contentOf(chapter: ChapterRef) = ChapterContent(listOf("file:///a.img"), null, null)

                        override suspend fun savedTitle(series: SeriesRef) =
                            SavedTitle("Saved Title", listOf(testChapter("c2", number = 2.0)))
                    },
                )

            val result = assertIs<OpenResult.Ready>(offline.open(ChapterRef(SERIES, "c2"), options))

            assertEquals(5, result.list.chapters.size)
            assertEquals(0L, dispatcher.scheduler.currentTime)
        }

    private fun offlineOpener(
        fixture: ReaderFixture,
        library: moe.boundless.data.library.LibraryRepository?,
    ) = ReaderOpener(
        fixture.installed,
        fixture.content,
        fixture.runtime,
        fixture.readMarks,
        fixture.history,
        object : DownloadedPages {
            override suspend fun contentOf(chapter: ChapterRef) = ChapterContent(listOf("file:///a.img"), null, null)

            override suspend fun savedTitle(series: SeriesRef) = SavedTitle("Saved Title", listOf(testChapter("c2", number = 2.0)))
        },
        library,
    )

    @Test
    fun `a saved chapter of a hidden library title is blocked when the source is down`() =
        runReaderTest(
            rules = hideMature,
            configure = {
                detailsHandler = { Outcome.Failure(AppError.Network("offline")) }
                chaptersHandler = { Outcome.Failure(AppError.Network("offline")) }
            },
        ) {
            val library =
                moe.boundless.data.testing
                    .FakeLibrary()
            library.add(
                moe.boundless.core.model.library
                    .NewLibraryEntry(SERIES, "Src", "Held", contentRating = ContentRating.Mature),
            )

            assertEquals(OpenResult.Blocked, offlineOpener(this, library).open(ChapterRef(SERIES, "c2"), options))
        }

    @Test
    fun `a saved chapter of an unknown title is blocked when a keyword rule cannot be judged`() =
        runReaderTest(
            rules = ContentRules(parental = ParentalSettings(blockedKeywords = listOf("gore"))),
            configure = {
                detailsHandler = { Outcome.Failure(AppError.Network("offline")) }
                chaptersHandler = { Outcome.Failure(AppError.Network("offline")) }
            },
        ) {
            assertEquals(OpenResult.Blocked, offlineOpener(this, null).open(ChapterRef(SERIES, "c2"), options))
        }
}
