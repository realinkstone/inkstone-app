package moe.boundless.feature.reader.session

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.data.testing.testManga
import moe.boundless.feature.reader.FAILURE
import moe.boundless.feature.reader.MANGA
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.platform.ReaderSeams
import moe.boundless.feature.reader.session.chapters.RecordingAccount
import moe.boundless.feature.reader.session.chapters.RecordingAutoDelete
import moe.boundless.feature.reader.session.chapters.RecordingTrackers
import moe.boundless.feature.reader.session.chapters.TrackedFinish
import moe.boundless.feature.reader.session.chapters.novelText
import moe.boundless.feature.reader.session.chapters.runSessionTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Finishing a chapter, its side effects, and a stitched strip whose progress cannot be trusted. */
class SessionControllerCompletionTest {
    private val paged = ReaderSettings(comics = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr))

    @Test
    fun `finishing a chapter records one marks it read and tells the trackers the account and auto delete`() {
        val account = RecordingAccount()
        val trackers = RecordingTrackers()
        val autoDelete = RecordingAutoDelete()
        runSessionTest(settings = ReaderSettings(comics = ComicReaderSettings(autoDeleteReadChapters = true))) {
            fixture.seams = ReaderSeams(account = account, trackers = trackers, autoDelete = autoDelete)
            start()
            onLane { progress.finished("c2") }

            assertEquals(1.0, row("c2")?.progressFraction)
            assertEquals(listOf("read src:m1 c2"), fixture.readMarks.calls)
            assertEquals(listOf(ChapterRef(SERIES, "c2")), account.finished)
            assertEquals(listOf(TrackedFinish(SERIES, 2.0, 5)), trackers.finished)
            assertEquals(account.finished, autoDelete.finished)
        }
    }

    @Test
    fun `auto delete is told only when the setting is on`() {
        val autoDelete = RecordingAutoDelete()
        runSessionTest {
            fixture.seams = ReaderSeams(autoDelete = autoDelete)
            start()
            onLane { progress.finished("c2") }

            assertTrue(autoDelete.finished.isEmpty())
        }
    }

    @Test
    fun `auto delete is not told when the read mark could not be written`() {
        val autoDelete = RecordingAutoDelete()
        val account = RecordingAccount()
        runSessionTest(settings = ReaderSettings(comics = ComicReaderSettings(autoDeleteReadChapters = true))) {
            fixture.seams = ReaderSeams(account = account, autoDelete = autoDelete)
            fixture.readMarks.failWith = FAILURE
            start()
            onLane { progress.finished("c2") }

            assertTrue(autoDelete.finished.isEmpty())
            assertEquals(1.0, row("c2")?.progressFraction)
            assertEquals(1, account.finished.size)
        }
    }

    @Test
    fun `a novel follows the auto delete setting of the novel reader`() {
        val autoDelete = RecordingAutoDelete()
        runSessionTest(
            details = testManga(MANGA, medium = SourceMedium.Novel),
            settings = ReaderSettings(novels = NovelReaderSettings(autoDeleteReadChapters = true)),
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(novelText()) } },
        ) {
            fixture.seams = ReaderSeams(autoDelete = autoDelete)
            start()
            onLane { progress.finished("c2") }

            assertEquals(1, autoDelete.finished.size)
        }
    }

    @Test
    fun `finishing a chapter again without leaving it does nothing more`() =
        runSessionTest {
            start()
            onLane { progress.finished("c2") }
            onLane { progress.finished("c2") }

            assertEquals(listOf("read src:m1 c2"), fixture.readMarks.calls)
        }

    @Test
    fun `a chapter whose read mark failed can be finished again in the same visit`() =
        runSessionTest {
            start()
            fixture.readMarks.failWith = FAILURE
            onLane { progress.finished("c2") }
            fixture.readMarks.failWith = null
            onLane { progress.finished("c2") }
            onLane { progress.finished("c2") }

            assertEquals(listOf("read src:m1 c2", "read src:m1 c2"), fixture.readMarks.calls)
        }

    @Test
    fun `finishing a chapter the list does not have does nothing`() =
        runSessionTest {
            start()
            onLane { progress.finished("nope") }

            assertTrue(fixture.readMarks.calls.isEmpty())
        }

    @Test
    fun `a finished chapter is marked read in incognito but nothing is recorded or sent to the account`() {
        val account = RecordingAccount()
        runSessionTest {
            fixture.incognito.set(true)
            fixture.seams = ReaderSeams(account = account)
            start()
            onLane { progress.finished("c2") }

            assertEquals(listOf("read src:m1 c2"), fixture.readMarks.calls)
            assertNull(row("c2"))
            // Trackers and the cloud account are paused in incognito by default.
            assertEquals(0, account.finished.size)
        }
    }

    @Test
    fun `a stitched strip report without the chapter's range writes nothing on its delay or on a flush`() =
        runSessionTest {
            start()
            onLane { progress.stitched(true) }
            moveTo(0.5)
            advance(10_000)
            assertEquals(0.0, row("c2")?.progressFraction)

            send(ReaderEvent.ScreenStopped)
            settle()
            assertEquals(0.0, row("c2")?.progressFraction)
        }

    @Test
    fun `a stitched strip records the chapter that comes into view`() =
        runSessionTest {
            start()
            onLane { progress.stitched(true) }
            moveTo(0.2, chapterId = "c3")

            assertEquals("c3", chapterId)
            assertEquals(2, state.chapter?.position)
            assertEquals(0.0, row("c3")?.progressFraction)
            assertEquals("Chapter 4", state.chapter?.nextLabel)
        }

    @Test
    fun `a step from a stitched strip goes on from the chapter in view`() =
        runSessionTest {
            start()
            onLane { progress.stitched(true) }
            moveTo(0.2, chapterId = "c3")
            send(ReaderEvent.NextChapter)
            settle()

            assertEquals("c4", chapterId)
            assertEquals(listOf("read src:m1 c3"), fixture.readMarks.calls)
        }

    @Test
    fun `a step out of a stitched strip trusts the progress of the chapter reached`() =
        runSessionTest {
            start()
            onLane { progress.stitched(true) }
            moveTo(0.2, chapterId = "c3")
            send(ReaderEvent.NextChapter)
            settle()
            assertEquals("c4", chapterId)

            moveTo(0.5)
            advance(4_000)
            assertEquals(0.5, row("c4")?.progressFraction)

            moveTo(0.1, chapterId = "c5")
            assertEquals("c4", chapterId, "a chapter shown alone does not follow a report for another")
        }

    @Test
    fun `a report for a chapter the list does not have is ignored`() =
        runSessionTest {
            start()
            onLane { progress.stitched(true) }
            moveTo(0.2, chapterId = "nope")

            assertEquals("c2", chapterId)
            assertNull(row("nope"))
        }

    @Test
    fun `a chapter that is shown alone is trusted again after a reload`() =
        runSessionTest {
            start()
            onLane { progress.stitched(true) }
            onLane { steps.reload() }
            moveTo(0.5)
            advance(4_000)

            assertEquals(0.5, row("c2")?.progressFraction)
        }

    @Test
    fun `a write armed before a chapter was finished does not put a lower share over the end`() =
        runSessionTest {
            start()
            moveTo(0.5)
            onLane { progress.finished("c2") }
            advance(10_000)
            assertEquals(1.0, row("c2")?.progressFraction)

            send(ReaderEvent.ScreenStopped)
            settle()
            assertEquals(1.0, row("c2")?.progressFraction)
        }

    @Test
    fun `a write armed before a step does not put a lower share over the chapter left`() =
        runSessionTest {
            start()
            moveTo(0.5)
            send(ReaderEvent.NextChapter)
            advance(10_000)

            assertEquals(1.0, row("c2")?.progressFraction)
            assertEquals(0.0, row("c3")?.progressFraction)
        }
}
