package moe.boundless.feature.reader.session

import kotlinx.coroutines.CompletableDeferred
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.NetworkGate
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.NovelReadingMode
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.data.testing.testManga
import moe.boundless.feature.reader.MANGA
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderProgress
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.comicPages
import moe.boundless.feature.reader.readState
import moe.boundless.feature.reader.session.chapters.novelText
import moe.boundless.feature.reader.session.chapters.runSessionTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** The next chapter fetched ahead: when the movement asks for it, what is kept, and what a step takes. */
class SessionControllerLookaheadTest {
    private val paged = ReaderSettings(comics = ComicReaderSettings(readingMode = ComicReadingMode.PagedLtr))

    @Test
    fun `the next chapter is fetched once at eighty percent and the next step takes it`() =
        runSessionTest {
            start()
            moveTo(0.79)
            assertEquals(listOf("m1/c2"), client.pagesCalls)

            moveTo(0.8)
            assertEquals(listOf("m1/c2", "m1/c3"), client.pagesCalls)
            moveTo(0.95)
            moveTo(1.0)
            assertEquals(2, client.pagesCalls.size)

            send(ReaderEvent.NextChapter)
            settle()
            assertEquals("c3", chapterId)
            assertEquals(2, client.pagesCalls.size, "the lookahead was consumed, not fetched again")

            onLane { steps.reload() }
            assertEquals(3, client.pagesCalls.size, "it is consumed once")
        }

    @Test
    fun `an empty answer is not kept so the chapter is asked for again when it opens`() =
        runSessionTest(
            configure = {
                pagesHandler = { _, id, _ ->
                    Outcome.Success(if (id == "c3") ChapterContent(emptyList(), null, null) else comicPages())
                }
            },
        ) {
            start()
            moveTo(0.9)
            assertEquals(listOf("m1/c2", "m1/c3"), client.pagesCalls)

            send(ReaderEvent.NextChapter)
            settle()
            assertEquals(3, client.pagesCalls.size)
            assertEquals(ReaderBody.Empty, state.body)
        }

    @Test
    fun `nothing is fetched ahead when preloading is off or there is no next chapter`() {
        runSessionTest(
            settings =
                ReaderSettings(comics = ComicReaderSettings(chapterNavigation = ChapterNavigationSettings(preloadNextChapter = false))),
        ) {
            start()
            moveTo(0.95)
            assertEquals(listOf("m1/c2"), client.pagesCalls)
        }
        runSessionTest(opened = ChapterRef(SERIES, "c5")) {
            start()
            moveTo(0.95)
            assertEquals(listOf("m1/c5"), client.pagesCalls)
        }
    }

    @Test
    fun `nothing is fetched ahead with Preload Ahead set to Never for a comic or a novel`() {
        runSessionTest(settings = ReaderSettings(comics = ComicReaderSettings(preloadPolicy = NetworkGate.Never))) {
            start()
            moveTo(0.95)
            assertEquals(listOf("m1/c2"), client.pagesCalls)
        }
        runSessionTest(
            details = testManga(MANGA, medium = SourceMedium.Novel),
            settings = ReaderSettings(novels = NovelReaderSettings(preloadPolicy = NetworkGate.Never)),
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(novelText()) } },
        ) {
            start()
            moveTo(0.95)
            assertEquals(listOf("m1/c2"), client.pagesCalls)
        }
    }

    @Test
    fun `the lookahead follows the chapter the skip rule would open`() =
        runSessionTest(
            settings =
                ReaderSettings(comics = ComicReaderSettings(chapterNavigation = ChapterNavigationSettings(skipReadChapters = true))),
        ) {
            start()
            fixture.readMarks.set(SERIES, readState("c3"))
            moveTo(0.9)

            assertEquals(listOf("m1/c2", "m1/c4"), client.pagesCalls)
            send(ReaderEvent.NextChapter)
            settle()
            assertEquals("c4", chapterId)
            assertEquals(2, client.pagesCalls.size)
        }

    @Test
    fun `a lookahead for a chapter the reader did not step to is dropped`() =
        runSessionTest {
            start()
            moveTo(0.9)
            onLane { steps.open("c5", null) }
            assertEquals(listOf("m1/c2", "m1/c3", "m1/c5"), client.pagesCalls)

            send(ReaderEvent.PreviousChapter)
            settle()
            assertEquals(listOf("m1/c2", "m1/c3", "m1/c5", "m1/c4"), client.pagesCalls)
        }

    @Test
    fun `a paged chapter of one page starts the lookahead at its first report`() =
        runSessionTest(
            settings = paged,
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(comicPages(1)) } },
        ) {
            start()
            onLane { host.update { it.copy(progress = ReaderProgress(fraction = 0.0, page = 0, pageCount = 1, cellCount = 1)) } }
            moveTo(0.0, page = 0)

            assertEquals(listOf("m1/c2", "m1/c3"), client.pagesCalls)
        }

    @Test
    fun `a paged chapter of one page counts its cells from the pages while the flow has not reported`() =
        runSessionTest(
            settings = paged,
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(comicPages(1)) } },
        ) {
            start()
            assertEquals(0, state.progress.cellCount)
            moveTo(0.0, page = 0)

            assertEquals(listOf("m1/c2", "m1/c3"), client.pagesCalls)
        }

    @Test
    fun `the cells the flow reported win over the pages of the chapter`() =
        runSessionTest(
            settings = paged,
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(comicPages(3)) } },
        ) {
            start()
            onLane { host.update { it.copy(progress = ReaderProgress(fraction = 0.0, page = 0, pageCount = 3, cellCount = 1)) } }
            moveTo(0.0, page = 0)

            assertEquals(listOf("m1/c2", "m1/c3"), client.pagesCalls)
        }

    @Test
    fun `a paged chapter is judged by its cells`() =
        runSessionTest(
            settings = paged,
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(comicPages(5)) } },
        ) {
            start()
            onLane { host.update { it.copy(progress = ReaderProgress(fraction = 0.5, page = 2, pageCount = 5, cellCount = 5)) } }
            moveTo(0.5, page = 2)
            assertEquals(1, client.pagesCalls.size)

            moveTo(0.75, page = 3)
            assertEquals(1, client.pagesCalls.size)
            moveTo(1.0, page = 4)
            assertEquals(2, client.pagesCalls.size)
        }

    @Test
    fun `a paged novel looks ahead two pages from the end`() =
        runSessionTest(
            details = testManga(MANGA, medium = SourceMedium.Novel),
            settings = ReaderSettings(novels = NovelReaderSettings(readingMode = NovelReadingMode.PagedLtr)),
            configure = { pagesHandler = { _, _, _ -> Outcome.Success(novelText()) } },
        ) {
            start()
            onLane { host.update { it.copy(progress = ReaderProgress(fraction = 0.3, page = 2, pageCount = 10, cellCount = 0)) } }
            moveTo(0.3, page = 2)
            assertEquals(1, client.pagesCalls.size)

            moveTo(0.8, page = 7)
            assertEquals(1, client.pagesCalls.size)
            moveTo(0.9, page = 8)
            assertEquals(2, client.pagesCalls.size)
        }

    @Test
    fun `a lookahead still running when the reader steps there is not waited for`() {
        val gate = CompletableDeferred<Outcome<ChapterContent>>()
        var calls = 0
        runSessionTest(
            configure = {
                pagesHandler = { _, id, _ ->
                    if (id == "c3") {
                        calls += 1
                        if (calls == 1) gate.await() else Outcome.Success(comicPages(2))
                    } else {
                        Outcome.Success(comicPages())
                    }
                }
            },
        ) {
            start()
            moveTo(0.9)
            send(ReaderEvent.NextChapter)
            settle()
            assertEquals(
                2,
                assertIs<ReaderBody.Comic>(state.body)
                    .book.chapters
                    .single()
                    .pages.size,
            )

            gate.complete(Outcome.Success(comicPages(9)))
            settle()
            assertEquals(
                2,
                assertIs<ReaderBody.Comic>(state.body)
                    .book.chapters
                    .single()
                    .pages.size,
            )
            assertEquals(listOf("m1/c2", "m1/c3", "m1/c3"), client.pagesCalls)
        }
    }
}
