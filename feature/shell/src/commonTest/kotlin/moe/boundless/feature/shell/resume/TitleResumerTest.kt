package moe.boundless.feature.shell.resume

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.data.library.ReadState
import moe.boundless.data.testing.FakeReadMarks
import moe.boundless.data.testing.FakeSourceClient
import moe.boundless.data.testing.FakeSourceRuntime
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testInstalled
import moe.boundless.data.testing.testManga
import moe.boundless.feature.shell.SRC
import moe.boundless.feature.shell.record
import kotlin.test.Test
import kotlin.test.assertEquals

/** The resolution of a record against the live list: a chapter when one is pinned down, the title's page for everything else. */
class TitleResumerTest {
    private val series = SeriesRef(SRC, "m1")
    private val page = ResumeOutcome.SeriesPage(series)
    private val runtime = FakeSourceRuntime()
    private val client = FakeSourceClient(SRC).also { runtime.clients[SRC] = it }
    private val marks = FakeReadMarks()
    private val resumer = TitleResumer(runtime, marks)

    init {
        serve()
    }

    private fun serve(vararg chapters: SourceChapter) {
        val list = chapters.toList().ifEmpty { List(5) { testChapter("c${it + 1}", "Chapter ${it + 1}", (it + 1).toDouble()) } }
        client.chaptersHandler = { Outcome.Success(list) }
        client.detailsHandler = { Outcome.Success(testManga(it)) }
    }

    private suspend fun resume(
        record: HistoryRecord = record("m1", at = 1_000),
        source: InstalledSource? = testInstalled(SRC),
        rules: ContentRules = ContentRules(),
    ): ResumeOutcome = resumer.resume(record, source, rules)

    @Test
    fun `a chapter in progress is the chapter`() =
        runTest {
            assertEquals(ResumeOutcome.Chapter(ChapterRef(series, "c2")), resume(record("m1", at = 1_000, number = 2.0, progress = 0.4)))
        }

    @Test
    fun `a finished chapter is followed by the next`() =
        runTest {
            assertEquals(ResumeOutcome.Chapter(ChapterRef(series, "c3")), resume(record("m1", at = 1_000, number = 2.0, progress = 0.98)))
        }

    @Test
    fun `a chapter marked read at its start is followed by the next`() =
        runTest {
            marks.set(series, ReadState(readChapterIds = setOf("c2")))

            assertEquals(ResumeOutcome.Chapter(ChapterRef(series, "c3")), resume(record("m1", at = 1_000, number = 2.0, progress = 0.01)))
        }

    @Test
    fun `a chapter marked read and left halfway stays on that chapter`() =
        runTest {
            marks.set(series, ReadState(readChapterIds = setOf("c2")))

            assertEquals(ResumeOutcome.Chapter(ChapterRef(series, "c2")), resume(record("m1", at = 1_000, number = 2.0, progress = 0.5)))
        }

    @Test
    fun `a renamed chapter is found again by its label`() =
        runTest {
            assertEquals(
                ResumeOutcome.Chapter(ChapterRef(series, "c4")),
                resume(record("m1", at = 1_000, number = null, chapter = "gone", label = "Chapter 4")),
            )
        }

    @Test
    fun `a label several chapters answer to is the page`() =
        runTest {
            serve(testChapter("x1", "Special", 0.0), testChapter("x2", "Special", 0.0))

            assertEquals(page, resume(record("m1", at = 1_000, number = null, chapter = "gone", label = "Special")))
        }

    @Test
    fun `a chapter the list no longer holds is the page`() =
        runTest {
            assertEquals(page, resume(record("m1", at = 1_000, number = 9.5, chapter = "gone", label = "Chapter 9.5")))
        }

    @Test
    fun `an empty list is the page`() =
        runTest {
            client.chaptersHandler = { Outcome.Success(emptyList()) }

            assertEquals(page, resume())
        }

    @Test
    fun `a source that is not installed is the page and nothing is fetched`() =
        runTest {
            assertEquals(page, resume(source = null))
            assertEquals(emptyList(), runtime.requested)
        }

    @Test
    fun `a source that is off is the page and nothing is fetched`() =
        runTest {
            assertEquals(page, resume(source = testInstalled(SRC, enabled = false)))
            assertEquals(emptyList(), runtime.requested)
        }

    @Test
    fun `a locked source is the page and an unlocked one is not`() =
        runTest {
            val restricted = testInstalled(SRC, rating = SourceContentRating.Restricted)

            // Inkstone opens restricted content by default, so the lock is built on purpose.
            val locked = ContentRules(ContentSettings(unrestrictedUnlocked = false))
            assertEquals(page, resume(source = restricted, rules = locked))
            assertEquals(emptyList(), runtime.requested)

            val unlocked = ContentRules(settings = ContentRules().settings.copy(unrestrictedUnlocked = true), signedIn = true)
            assertEquals(ResumeOutcome.Chapter(ChapterRef(series, "c2")), resume(source = restricted, rules = unlocked))
        }

    @Test
    fun `a title the stored rating hides is the page and nothing is fetched`() =
        runTest {
            assertEquals(page, resume(record("m1", at = 1_000, rating = ContentRating.Restricted)))
            assertEquals(emptyList(), runtime.requested)
        }

    @Test
    fun `a title the live rating hides is the page`() =
        runTest {
            client.detailsHandler = { Outcome.Success(testManga(it, contentRating = ContentRating.Mature)) }

            assertEquals(page, resume(rules = ContentRules(ContentSettings(matureAction = ContentAction.Hide))))
        }

    @Test
    fun `a rating the rules only blur still resumes`() =
        runTest {
            client.detailsHandler = { Outcome.Success(testManga(it, contentRating = ContentRating.Mature)) }

            assertEquals(ResumeOutcome.Chapter(ChapterRef(series, "c2")), resume())
            assertEquals(ResumeOutcome.Chapter(ChapterRef(series, "c2")), resume(rules = ContentRules(signedIn = true)))
        }

    @Test
    fun `a source that does not load is the page`() =
        runTest {
            runtime.loadFailures[SRC] = AppError.Source("The source could not start.")

            assertEquals(page, resume())
        }

    @Test
    fun `a failed chapter list is the page`() =
        runTest {
            client.chaptersHandler = { Outcome.Failure(AppError.Network("The site did not answer.")) }

            assertEquals(page, resume())
        }

    @Test
    fun `failed details are the page`() =
        runTest {
            client.detailsHandler = { Outcome.Failure(AppError.Parse("Unreadable.")) }

            assertEquals(page, resume())
        }

    @Test
    fun `the list and the details are asked for the title of the record`() =
        runTest {
            resume(record("m7", at = 1_000))

            assertEquals(listOf("m7"), client.chaptersCalls)
            assertEquals(listOf("m7"), client.detailsCalls)
        }
}
