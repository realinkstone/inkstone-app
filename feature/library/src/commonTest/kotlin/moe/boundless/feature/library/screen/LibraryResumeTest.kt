package moe.boundless.feature.library.screen

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.data.library.ReadState
import moe.boundless.data.testing.testChapter
import moe.boundless.data.testing.testHistoryRecord
import moe.boundless.data.testing.testInstalled
import moe.boundless.feature.library.LibraryDestination
import moe.boundless.feature.library.LibraryEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LibraryResumeTest {
    private val series = seriesOf("m1")
    private val key = "ext:m1"

    private fun chapters(count: Int = 5): List<SourceChapter> =
        List(count) {
            testChapter("c${it + 1}", "Chapter ${it + 1}", (it + 1).toDouble())
        }

    private fun row(
        chapterId: String,
        number: Double? = null,
        label: String = "Chapter ?",
        progress: Double = 0.4,
        at: Long = 1_000L,
    ): HistoryRecord =
        testHistoryRecord(mangaId = "m1", chapterId = chapterId, number = number, progress = progress, at = at).copy(chapterLabel = label)

    private fun LibraryFixture.openChapter(): ChapterRef? = (state.navRequest?.destination as? LibraryDestination.OpenChapter)?.chapter

    private fun LibraryFixture.ready(
        list: List<SourceChapter> = chapters(),
        history: HistoryRecord? = null,
    ) {
        library.seed(entry("m1", title = "The Title"))
        client.chaptersHandler = { Outcome.Success(list) }
        if (history != null) this.history.seed(history)
        settle()
    }

    @Test
    fun `a title with no history opens its page`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.ready()

            f.send(LibraryEvent.Resume(key))

            assertEquals(LibraryDestination.OpenSeries(series), f.state.navRequest?.destination)
            assertTrue(f.client.chaptersCalls.isEmpty())
        }

    @Test
    fun `a chapter in progress reopens that chapter`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.ready(history = row("c2", number = 2.0, progress = 0.4))

            f.send(LibraryEvent.Resume(key))

            assertEquals(ChapterRef(series, "c2"), f.openChapter())
            assertNull(f.state.chapterChoices)
        }

    @Test
    fun `a finished chapter opens the next one`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.ready(history = row("c2", number = 2.0, progress = 0.99))

            f.send(LibraryEvent.Resume(key))

            assertEquals(ChapterRef(series, "c3"), f.openChapter())
        }

    @Test
    fun `a chapter marked read and left at its start also opens the next one`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.ready(history = row("c2", number = 2.0, progress = 0.0))
            f.readMarks.set(series, ReadState(readChapterIds = setOf("c2")))

            f.send(LibraryEvent.Resume(key))

            assertEquals(ChapterRef(series, "c3"), f.openChapter())
        }

    @Test
    fun `the newest row of the title is the one resumed`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.ready()
            f.history.seed(row("c4", number = 4.0, at = 500L), row("c1", number = 1.0, at = 900L))

            f.send(LibraryEvent.Resume(key))

            assertEquals(ChapterRef(series, "c1"), f.openChapter())
        }

    @Test
    fun `a chapter that is gone is found again by its label`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.ready(history = row("old-id", number = null, label = "Chapter 3"))

            f.send(LibraryEvent.Resume(key))

            assertEquals(ChapterRef(series, "c3"), f.openChapter())
        }

    @Test
    fun `several chapters with the saved label are a question and the answer opens one`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            val list = chapters(3) + listOf(testChapter("x1", "Special", 0.0), testChapter("x2", "Special", 0.0))
            f.ready(list = list, history = row("old-id", number = null, label = "Special"))

            f.send(LibraryEvent.Resume(key))

            val question = assertNotNull(f.state.chapterChoices)
            assertTrue(question.ambiguous)
            assertEquals("The Title", question.seriesTitle)
            assertEquals("Special", question.savedLabel)
            assertEquals(listOf("x1", "x2"), question.choices.map { it.chapterId })
            assertNull(f.state.navRequest)

            f.send(LibraryEvent.ChooseChapter("c1"))
            assertNull(f.state.navRequest)
            assertNotNull(f.state.chapterChoices)

            f.send(LibraryEvent.ChooseChapter("x2"))
            assertEquals(ChapterRef(series, "x2"), f.openChapter())
            assertNull(f.state.chapterChoices)
        }

    @Test
    fun `a chapter the source no longer lists offers the whole list with the closest highlighted`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.ready(history = row("old-id", number = 3.5, label = "Chapter 3.5"))

            f.send(LibraryEvent.Resume(key))

            val question = assertNotNull(f.state.chapterChoices)
            assertEquals(false, question.ambiguous)
            assertEquals(5, question.choices.size)
            assertNotNull(question.highlightChapterId)
            assertEquals("Chapter 3.5", question.savedLabel)

            f.send(LibraryEvent.DismissChapterChoices)
            assertNull(f.state.chapterChoices)
            f.send(LibraryEvent.ChooseChapter("c2"))
            assertNull(f.state.navRequest)
        }

    @Test
    fun `a source that is gone is a message`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("m1", source = "gone"))
            f.history.seed(testHistoryRecord(mangaId = "m1", sourceId = "gone"))
            f.settle()

            f.send(LibraryEvent.Resume("gone:m1"))

            assertEquals("This source is not installed.", f.state.message?.text)
            assertEquals(true, f.state.message?.isError)
            assertNull(f.state.navRequest)
        }

    @Test
    fun `a source that is switched off or locked is a message`() =
        runScreenTest { dispatcher ->
            // Inkstone opens restricted content by default, so the lock is built on purpose.
            val f = LibraryFixture(dispatcher, rules = ContentRules(ContentSettings(unrestrictedUnlocked = false)))
            f.ready(history = row("c2", number = 2.0))
            f.installed.setEnabled(SRC, false)
            f.settle()

            f.send(LibraryEvent.Resume(key))
            assertEquals("This source is switched off.", f.state.message?.text)

            f.installed.setEnabled(SRC, true)
            f.installed.add(testInstalled(SRC, rating = SourceContentRating.Restricted))
            f.settle()
            f.send(LibraryEvent.Resume(key))
            assertEquals(LibraryTexts.SOURCE_LOCKED, f.state.message?.text)
            assertNull(f.state.navRequest)
        }

    @Test
    fun `a title the rules hide is a message and not an open`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher, libraryActions = LibraryContentSettings(matureAction = ContentAction.Hide))
            f.library.seed(entry("m1", rating = ContentRating.Mature))
            f.client.chaptersHandler = { Outcome.Success(chapters()) }
            f.history.seed(row("c2", number = 2.0))
            f.settle()

            f.send(LibraryEvent.Resume(key))

            assertEquals(LibraryTexts.HIDDEN, f.state.message?.text)
            assertNull(f.state.navRequest)
            assertTrue(f.client.chaptersCalls.isEmpty())
        }

    @Test
    fun `a failing chapter list and an empty one are messages`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.ready(history = row("c2", number = 2.0))
            f.client.chaptersHandler = { Outcome.Failure(AppError.Network("The source is down.")) }

            f.send(LibraryEvent.Resume(key))
            assertEquals("The source is down.", f.state.message?.text)

            f.client.chaptersHandler = { Outcome.Success(emptyList()) }
            f.send(LibraryEvent.Resume(key))
            assertEquals("\"The Title\" has no chapters to reopen.", f.state.message?.text)
            assertNull(f.state.navRequest)
        }

    @Test
    fun `a failing source load is a message`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.ready(history = row("c2", number = 2.0))
            f.runtime.loadFailures[SRC] = AppError.Source("The source would not load.")

            f.send(LibraryEvent.Resume(key))

            assertEquals("The source would not load.", f.state.message?.text)
        }

    @Test
    fun `a second tap while the first is fetching does nothing`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.ready(history = row("c2", number = 2.0))
            val gate = CompletableDeferred<Unit>()
            f.client.chaptersHandler = {
                gate.await()
                Outcome.Success(chapters())
            }

            f.vm.onEvent(LibraryEvent.Resume(key))
            f.settle()
            f.vm.onEvent(LibraryEvent.Resume(key))
            f.settle()
            gate.complete(Unit)
            f.settle()

            assertEquals(1, f.client.chaptersCalls.size)
            assertEquals(ChapterRef(series, "c2"), f.openChapter())
        }

    @Test
    fun `a key that is not a title is ignored`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.ready()

            f.send(LibraryEvent.Resume("nonsense"))

            assertNull(f.state.navRequest)
            assertNull(f.state.message)
        }

    @Test
    fun `the Continue card of a started title resumes it`() =
        runScreenTest { dispatcher ->
            val f = LibraryFixture(dispatcher)
            f.library.seed(entry("m1", known = 10))
            f.library.setReadStats(series, readCount = 2, lastReadAtEpochMillis = 7)
            f.client.chaptersHandler = { Outcome.Success(chapters()) }
            f.history.seed(row("c3", number = 3.0, progress = 0.5))
            f.settle()
            val card = f.state.continueReading.single()

            f.send(LibraryEvent.Resume(card.key))

            assertEquals(ChapterRef(series, "c3"), f.openChapter())
        }
}
