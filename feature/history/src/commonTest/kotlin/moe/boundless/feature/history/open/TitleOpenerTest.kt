package moe.boundless.feature.history.open

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.InstalledSource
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
import moe.boundless.feature.history.grouping.SRC
import moe.boundless.feature.history.grouping.rec
import moe.boundless.feature.history.grouping.seriesOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TitleOpenerTest {
    private val runtime = FakeSourceRuntime()
    private val client = FakeSourceClient(SRC).also { runtime.clients[SRC] = it }
    private val readMarks = FakeReadMarks()
    private val opener = TitleOpener(runtime, readMarks)
    private val source = testInstalled(SRC)
    private val series = seriesOf("m1")

    init {
        client.chaptersHandler = { Outcome.Success(chapters()) }
        client.detailsHandler = { Outcome.Success(testManga(it)) }
    }

    private fun chapters(count: Int = 5): List<SourceChapter> =
        List(count) {
            testChapter("c${it + 1}", "Chapter ${it + 1}", (it + 1).toDouble())
        }

    private fun saved(
        chapter: String,
        number: Double? = null,
        label: String = "Chapter ?",
        progress: Double = 0.4,
        rating: ContentRating? = null,
    ): HistoryRecord =
        rec("The Title", manga = "m1", chapter = chapter, number = number, label = label, progress = progress, rating = rating)

    private suspend fun run(
        record: HistoryRecord,
        mode: OpenMode = OpenMode.Open,
        installed: InstalledSource? = source,
        rules: ContentRules = ContentRules(),
    ): OpenOutcome = opener.open(OpenRequest(record, mode, installed, rules))

    private fun chapterOf(outcome: OpenOutcome): ChapterRef = assertIs<OpenOutcome.Chapter>(outcome).chapter

    @Test
    fun `open reopens the saved chapter even when it was finished`() =
        runTest {
            val outcome = run(saved("c2", number = 2.0, progress = 0.99))

            assertEquals(ChapterRef(series, "c2"), chapterOf(outcome))
        }

    @Test
    fun `resume moves past a finished chapter`() =
        runTest {
            val outcome = run(saved("c2", number = 2.0, progress = 0.99), OpenMode.Resume)

            assertEquals(ChapterRef(series, "c3"), chapterOf(outcome))
        }

    @Test
    fun `resume reopens a chapter that is in progress`() =
        runTest {
            val outcome = run(saved("c2", number = 2.0, progress = 0.4), OpenMode.Resume)

            assertEquals(ChapterRef(series, "c2"), chapterOf(outcome))
        }

    @Test
    fun `resume also moves past a chapter marked read and left at its start`() =
        runTest {
            readMarks.set(series, ReadState(readChapterIds = setOf("c2")))

            val outcome = run(saved("c2", number = 2.0, progress = 0.0), OpenMode.Resume)

            assertEquals(ChapterRef(series, "c3"), chapterOf(outcome))
        }

    @Test
    fun `open ignores the read marks`() =
        runTest {
            readMarks.set(series, ReadState(readChapterIds = setOf("c2")))

            val outcome = run(saved("c2", number = 2.0, progress = 0.0))

            assertEquals(ChapterRef(series, "c2"), chapterOf(outcome))
        }

    @Test
    fun `resume stays on the last chapter when it is finished`() =
        runTest {
            val outcome = run(saved("c5", number = 5.0, progress = 1.0), OpenMode.Resume)

            assertEquals(ChapterRef(series, "c5"), chapterOf(outcome))
        }

    @Test
    fun `a chapter that is gone is found again by its label`() =
        runTest {
            for (mode in OpenMode.entries) {
                val outcome = run(saved("old-id", number = null, label = "Chapter 3"), mode)

                assertEquals(ChapterRef(series, "c3"), chapterOf(outcome), mode.name)
            }
        }

    @Test
    fun `several chapters with the saved label are a question that lists them`() =
        runTest {
            client.chaptersHandler =
                { Outcome.Success(chapters(3) + listOf(testChapter("x1", "Special", 0.0), testChapter("x2", "Special", 0.0))) }

            val question = assertIs<OpenOutcome.Question>(run(saved("old-id", label = "Special"))).choices

            assertTrue(question.ambiguous)
            assertEquals("The Title", question.seriesTitle)
            assertEquals("Special", question.savedLabel)
            assertEquals(listOf("x1", "x2"), question.choices.map { it.chapterId })
            assertEquals(listOf("Special", "Special"), question.choices.map { it.title })
        }

    @Test
    fun `a chapter the source no longer lists offers the whole list with the closest highlighted`() =
        runTest {
            val question =
                assertIs<OpenOutcome.Question>(
                    run(saved("old-id", number = 3.5, label = "Chapter 3.5"), OpenMode.Resume),
                ).choices

            assertFalse(question.ambiguous)
            assertEquals(5, question.choices.size)
            assertEquals("Chapter 3.5", question.savedLabel)
            assertTrue(question.highlightChapterId == "c3" || question.highlightChapterId == "c4")
        }

    @Test
    fun `a chapter with no name is offered as its place in the list`() =
        runTest {
            client.chaptersHandler = { Outcome.Success(listOf(testChapter("c1", "", 1.0), testChapter("c2", "", 2.0))) }

            val question = assertIs<OpenOutcome.Question>(run(saved("old-id", label = "Nowhere"))).choices

            assertEquals(listOf("Chapter 1", "Chapter 2"), question.choices.map { it.title })
        }

    // Where it cannot open

    @Test
    fun `a source that is gone is a message and nothing is fetched`() =
        runTest {
            val outcome = run(saved("c2", number = 2.0), installed = null)

            assertEquals(OpenOutcome.Failed("This source is not installed."), outcome)
            assertTrue(runtime.requested.isEmpty())
        }

    @Test
    fun `a source that is switched off is a message`() =
        runTest {
            val outcome = run(saved("c2", number = 2.0), installed = testInstalled(SRC, enabled = false))

            assertEquals(OpenOutcome.Failed("This source is switched off."), outcome)
            assertTrue(runtime.requested.isEmpty())
        }

    @Test
    fun `a restricted source is locked until restricted content is unlocked`() =
        runTest {
            val restricted = testInstalled(SRC, rating = SourceContentRating.Restricted)

            // Inkstone opens restricted content by default, so the lock is built on purpose.
            val locked = ContentRules(ContentSettings(unrestrictedUnlocked = false))

            assertEquals(
                OpenOutcome.Failed("This source is locked until restricted content is unlocked."),
                run(saved("c2", number = 2.0), installed = restricted, rules = locked),
            )
            val unlocked =
                ContentRules(
                    ContentSettings(unrestrictedUnlocked = true, restrictedAction = ContentAction.Show),
                    true,
                )
            assertEquals(ChapterRef(series, "c2"), chapterOf(run(saved("c2", number = 2.0), installed = restricted, rules = unlocked)))
        }

    @Test
    fun `a title the rules hide is a message and nothing is fetched`() =
        runTest {
            val hideMature = ContentRules(ContentSettings(matureAction = ContentAction.Hide))
            val outcome = run(saved("c2", number = 2.0, rating = ContentRating.Mature), rules = hideMature)

            assertEquals(OpenOutcome.Failed("This title is hidden by your content settings."), outcome)
            assertTrue(runtime.requested.isEmpty())
        }

    @Test
    fun `a title whose live details are hidden by the rules is a message`() =
        runTest {
            client.detailsHandler = { Outcome.Success(testManga(it, contentRating = ContentRating.Restricted)) }

            val outcome = run(saved("c2", number = 2.0, rating = null))

            assertEquals(OpenOutcome.Failed("This title is hidden by your content settings."), outcome)
        }

    @Test
    fun `a title the rules only blur still opens`() =
        runTest {
            client.detailsHandler = { Outcome.Success(testManga(it, contentRating = ContentRating.Mature)) }

            val outcome = run(saved("c2", number = 2.0, rating = ContentRating.Mature), rules = ContentRules(signedIn = true))

            assertEquals(ChapterRef(series, "c2"), chapterOf(outcome))
        }

    @Test
    fun `the text of the engine is the message when the source cannot be loaded`() =
        runTest {
            runtime.loadFailures[SRC] = AppError.Source("The script did not load.")

            assertEquals(OpenOutcome.Failed("The script did not load."), run(saved("c2", number = 2.0)))
        }

    @Test
    fun `the text of the engine is the message when the chapters cannot be fetched`() =
        runTest {
            client.chaptersHandler = { Outcome.Failure(AppError.Network("Timed out.")) }

            assertEquals(OpenOutcome.Failed("Timed out."), run(saved("c2", number = 2.0)))
        }

    @Test
    fun `the text of the engine is the message when the details cannot be fetched`() =
        runTest {
            client.detailsHandler = { Outcome.Failure(AppError.Source("No such title.")) }

            assertEquals(OpenOutcome.Failed("No such title."), run(saved("c2", number = 2.0)))
        }

    @Test
    fun `a title with no chapters is a message naming it`() =
        runTest {
            client.chaptersHandler = { Outcome.Success(emptyList()) }

            assertEquals(OpenOutcome.Failed("\"The Title\" has no chapters to reopen."), run(saved("c2", number = 2.0)))
        }

    @Test
    fun `the chapters and the details are both asked for the title`() =
        runTest {
            run(saved("c2", number = 2.0))

            assertEquals(listOf("m1"), client.chaptersCalls)
            assertEquals(listOf("m1"), client.detailsCalls)
            assertEquals(listOf(SRC), runtime.requested)
        }

    @Test
    fun `a call that is cancelled stops and gives no outcome`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            client.chaptersHandler = {
                gate.await()
                Outcome.Success(chapters())
            }

            val running = async { run(saved("c2", number = 2.0)) }
            advanceUntilIdle()
            running.cancel()
            advanceUntilIdle()

            assertTrue(running.isCancelled)
        }
}
