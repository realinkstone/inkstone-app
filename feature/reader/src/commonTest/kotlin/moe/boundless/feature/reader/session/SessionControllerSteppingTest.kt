package moe.boundless.feature.reader.session

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.data.testing.testManga
import moe.boundless.feature.reader.FAILURE
import moe.boundless.feature.reader.MANGA
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderToastIcon
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.readState
import moe.boundless.feature.reader.session.chapters.novelText
import moe.boundless.feature.reader.session.chapters.runSessionTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Next, Previous, jumps and the toasts and marks that come with a chapter change, through the real holder and controllers. */
class SessionControllerSteppingTest {
    private val skipRead =
        ReaderSettings(comics = ComicReaderSettings(chapterNavigation = ChapterNavigationSettings(skipReadChapters = true)))

    @Test
    fun `next opens the chapter after the one on screen and previous the one before`() =
        runSessionTest {
            start()
            send(ReaderEvent.NextChapter)
            settle()

            assertEquals("c3", chapterId)
            assertEquals(
                "c3",
                assertIs<ReaderBody.Comic>(state.body)
                    .book.chapters
                    .single()
                    .chapterId,
            )
            assertEquals(2, state.chapter?.position)

            send(ReaderEvent.PreviousChapter)
            settle()

            assertEquals("c2", chapterId)
            assertEquals(listOf("m1/c2", "m1/c3", "m1/c2"), client.pagesCalls)
        }

    @Test
    fun `the dock names the neighbours of the chapter reached`() =
        runSessionTest {
            start()
            send(ReaderEvent.NextChapter)
            settle()

            val chapter = assertNotNull(state.chapter)
            assertEquals("Chapter 3", chapter.label)
            assertEquals("Chapter 4", chapter.nextLabel)
            assertEquals("Chapter 2", chapter.previousLabel)
            assertTrue(chapter.hasPrevious && chapter.hasNext)
        }

    @Test
    fun `next passes over chapters read since the reader opened and says how many`() =
        runSessionTest(opened = ChapterRef(SERIES, "c1"), settings = skipRead) {
            start()
            fixture.readMarks.set(SERIES, readState("c2", "c3"))
            send(ReaderEvent.NextChapter)
            settle()

            assertEquals("c4", chapterId)
            assertEquals("Skipped 2 read chapters", state.toast?.text)
            assertEquals(ReaderToastIcon.SkippedChapters, state.toast?.icon)
            assertEquals(listOf("read src:m1 c1"), fixture.readMarks.calls)
        }

    @Test
    fun `one skipped chapter is named in the singular`() =
        runSessionTest(opened = ChapterRef(SERIES, "c1"), settings = skipRead) {
            start()
            fixture.readMarks.set(SERIES, readState("c2"))
            send(ReaderEvent.NextChapter)
            settle()

            assertEquals("c3", chapterId)
            assertEquals("Skipped 1 read chapter", state.toast?.text)
        }

    @Test
    fun `previous passes over read chapters too`() =
        runSessionTest(opened = ChapterRef(SERIES, "c4"), settings = skipRead) {
            start()
            fixture.readMarks.set(SERIES, readState("c2", "c3"))
            send(ReaderEvent.PreviousChapter)
            settle()

            assertEquals("c1", chapterId)
            assertEquals("Skipped 2 read chapters", state.toast?.text)
            assertTrue(fixture.readMarks.calls.isEmpty(), "going back finishes nothing")
        }

    @Test
    fun `when every chapter that way is read the plain neighbour opens and nothing is skipped`() =
        runSessionTest(opened = ChapterRef(SERIES, "c1"), settings = skipRead) {
            start()
            fixture.readMarks.set(SERIES, readState("c2", "c3", "c4", "c5"))
            send(ReaderEvent.NextChapter)
            settle()

            assertEquals("c2", chapterId)
            assertNull(state.toast)
        }

    @Test
    fun `with the setting off every chapter is stepped through`() =
        runSessionTest(opened = ChapterRef(SERIES, "c1")) {
            start()
            fixture.readMarks.set(SERIES, readState("c2", "c3"))
            send(ReaderEvent.NextChapter)
            settle()

            assertEquals("c2", chapterId)
            assertNull(state.toast)
        }

    @Test
    fun `the first chapter says so and stays`() =
        runSessionTest(opened = ChapterRef(SERIES, "c1")) {
            start()
            send(ReaderEvent.PreviousChapter)
            settle()

            assertEquals("c1", chapterId)
            assertEquals("This is the first chapter.", state.toast?.text)
            assertEquals(ReaderToastIcon.FirstChapter, state.toast?.icon)
            assertTrue(fixture.readMarks.calls.isEmpty())
            assertEquals(listOf("m1/c1"), client.pagesCalls)
        }

    @Test
    fun `the last chapter says caught up and is marked read`() =
        runSessionTest(opened = ChapterRef(SERIES, "c5")) {
            start()
            send(ReaderEvent.NextChapter)
            settle()

            assertEquals("c5", chapterId)
            assertEquals("You're all caught up. No newer chapters yet.", state.toast?.text)
            assertEquals(ReaderToastIcon.CaughtUp, state.toast?.icon)
            assertEquals(listOf("read src:m1 c5"), fixture.readMarks.calls)
            assertEquals(1.0, row("c5")?.progressFraction)
            assertIs<ReaderBody.Comic>(state.body)
        }

    @Test
    fun `a next off a last chapter that never loaded says caught up and claims nothing`() =
        runSessionTest(
            opened = ChapterRef(SERIES, "c5"),
            configure = { pagesHandler = { _, _, _ -> Outcome.Failure(FAILURE) } },
        ) {
            start()
            assertIs<ReaderBody.Failed>(state.body)
            send(ReaderEvent.NextChapter)
            settle()

            assertEquals(ReaderToastIcon.CaughtUp, state.toast?.icon)
            assertTrue(fixture.readMarks.calls.isEmpty())
            assertEquals(0.0, row("c5")?.progressFraction)
        }

    @Test
    fun `asking for the end of the series again claims nothing twice`() =
        runSessionTest(opened = ChapterRef(SERIES, "c5")) {
            start()
            send(ReaderEvent.NextChapter)
            settle()
            send(ReaderEvent.NextChapter)
            settle()

            assertEquals(listOf("read src:m1 c5"), fixture.readMarks.calls)
        }

    @Test
    fun `leaving a chapter by next records it finished and marks it read`() =
        runSessionTest {
            start()
            send(ReaderEvent.NextChapter)
            settle()

            assertEquals(1.0, row("c2")?.progressFraction)
            assertEquals(0.0, row("c3")?.progressFraction)
            assertEquals(listOf("read src:m1 c2"), fixture.readMarks.calls)
        }

    @Test
    fun `leaving a chapter by previous keeps its position and marks nothing`() =
        runSessionTest {
            start()
            moveTo(0.4)
            send(ReaderEvent.PreviousChapter)
            settle()

            assertEquals(0.4, row("c2")?.progressFraction)
            assertTrue(fixture.readMarks.calls.isEmpty())
        }

    @Test
    fun `a step off a chapter that never loaded claims nothing`() =
        runSessionTest(configure = { pagesHandler = { _, _, _ -> Outcome.Failure(FAILURE) } }) {
            start()
            assertIs<ReaderBody.Failed>(state.body)
            send(ReaderEvent.NextChapter)
            settle()

            assertEquals("c3", chapterId)
            assertTrue(fixture.readMarks.calls.isEmpty())
            assertEquals(0.0, row("c2")?.progressFraction)
        }

    @Test
    fun `a step off an empty or locked chapter counts as leaving a loaded one`() =
        runSessionTest(configure = { pagesHandler = { _, _, _ -> Outcome.Success(ChapterContent(emptyList(), null, null)) } }) {
            start()
            assertEquals(ReaderBody.Empty, state.body)
            send(ReaderEvent.NextChapter)
            settle()

            assertEquals(listOf("read src:m1 c2"), fixture.readMarks.calls)
        }

    @Test
    fun `a title card names the chapter reached and where it sits in the list`() =
        runSessionTest(settings = CARD_ON) {
            start()
            send(ReaderEvent.NextChapter)
            settle()

            val card = assertNotNull(state.arrival)
            assertEquals("Chapter 3", card.label)
            assertEquals(3, card.position)
            assertEquals(true, card.forward)
            assertNull(state.toast)
        }

    @Test
    fun `going back shows the card from the other side`() =
        runSessionTest(settings = CARD_ON) {
            start()
            send(ReaderEvent.PreviousChapter)
            settle()

            val card = assertNotNull(state.arrival)
            assertEquals("Chapter 1", card.label)
            assertEquals(false, card.forward)
        }

    @Test
    fun `no card shows when the title card is off`() =
        runSessionTest(settings = ReaderSettings(comics = ComicReaderSettings(chapterTitleCard = false))) {
            start()
            send(ReaderEvent.NextChapter)
            settle()

            assertNull(state.arrival)
            assertNull(state.toast)
        }

    @Test
    fun `the card goes when the view says it was shown`() =
        runSessionTest(settings = CARD_ON) {
            start()
            send(ReaderEvent.NextChapter)
            settle()
            val card = assertNotNull(state.arrival)

            send(ReaderEvent.ArrivalShown(card.id + 1))
            settle()
            assertNotNull(state.arrival)

            send(ReaderEvent.ArrivalShown(card.id))
            settle()
            assertNull(state.arrival)
        }

    @Test
    fun `a novel gets the title card and names skipped chapters`() =
        runSessionTest(
            details = testManga(MANGA, medium = SourceMedium.Novel),
            opened = ChapterRef(SERIES, "c1"),
            settings =
                ReaderSettings(
                    comics =
                        ComicReaderSettings(
                            chapterNavigation = ChapterNavigationSettings(skipReadChapters = true),
                            chapterTitleCard = true,
                        ),
                ),
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(novelText()) } },
        ) {
            start()
            send(ReaderEvent.NextChapter)
            settle()
            assertNull(state.toast)
            assertNotNull(state.arrival)
            assertIs<ReaderBody.Novel>(state.body)

            fixture.readMarks.set(SERIES, readState("c3", "c4"))
            send(ReaderEvent.NextChapter)
            settle()
            assertEquals("c5", chapterId)
            assertEquals("Skipped 2 read chapters", state.toast?.text)
        }
}

// The chapter title card is off by default; the tests of the card turn it on.
private val CARD_ON = ReaderSettings(comics = ComicReaderSettings(chapterTitleCard = true))
