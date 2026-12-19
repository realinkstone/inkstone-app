package moe.boundless.feature.reader.comic.flow

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.PullSensitivity
import moe.boundless.feature.reader.SERIES
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A paged swipe past the first or last cell: Pull's threshold in Pull, more than 70 in every other mode (design 8.3). */
class ComicFlowOverscrollTest {
    private fun paged(
        mode: ChapterNavigationMode,
        sensitivity: PullSensitivity = PullSensitivity.Normal,
    ) = ComicReaderSettings(
        readingMode = ComicReadingMode.PagedLtr,
        chapterNavigation = navigation(mode, sensitivity, preload = false),
    )

    @Test
    fun `buttons need more than seventy and go either way`() =
        runFlowTest(comic = paged(ChapterNavigationMode.Buttons)) {
            start()

            overscroll(forward = true, distance = 70.0)
            overscroll(forward = false, distance = 70.0)
            assertEquals("c2", chapterId)

            overscroll(forward = true, distance = 71.0)
            assertEquals("c3", chapterId)

            overscroll(forward = false, distance = 71.0)
            assertEquals("c2", chapterId)
        }

    @Test
    fun `auto advance and infinite scroll act as buttons for a paged swipe`() {
        for (mode in listOf(ChapterNavigationMode.AutoAdvance, ChapterNavigationMode.InfiniteScroll)) {
            runFlowTest(comic = paged(mode)) {
                start()

                overscroll(forward = true, distance = 70.0)
                assertEquals("c2", chapterId, "$mode at seventy")

                overscroll(forward = true, distance = 71.0)
                assertEquals("c3", chapterId, "$mode past seventy")
            }
        }
    }

    @Test
    fun `pull needs the threshold of its sensitivity and not a point below it`() {
        val thresholds = listOf(PullSensitivity.Light to 56.0, PullSensitivity.Normal to 80.0, PullSensitivity.Firm to 120.0)
        for ((sensitivity, threshold) in thresholds) {
            runFlowTest(comic = paged(ChapterNavigationMode.Pull, sensitivity)) {
                start()

                overscroll(forward = true, distance = threshold - 1)
                assertEquals("c2", chapterId, "${sensitivity.name} below")

                overscroll(forward = true, distance = threshold)
                assertEquals("c3", chapterId, "${sensitivity.name} at")
            }
        }
    }

    @Test
    fun `pull backward needs the same threshold`() =
        runFlowTest(comic = paged(ChapterNavigationMode.Pull, PullSensitivity.Firm)) {
            start()

            overscroll(forward = false, distance = 119.0)
            assertEquals("c2", chapterId)

            overscroll(forward = false, distance = 120.0)
            assertEquals("c1", chapterId)
        }

    @Test
    fun `swiping past the end of the last chapter finishes it at seventy even in pull`() {
        for (mode in listOf(ChapterNavigationMode.Buttons, ChapterNavigationMode.Pull)) {
            runFlowTest(comic = paged(mode, PullSensitivity.Firm), opened = ChapterRef(SERIES, "c5")) {
                start()

                overscroll(forward = true, distance = 70.0)
                assertTrue(fixture.readMarks.calls.isEmpty(), "$mode at seventy")

                overscroll(forward = true, distance = 71.0)

                assertEquals(listOf("read src:m1 c5"), fixture.readMarks.calls, "$mode past seventy")
                assertEquals("c5", chapterId)
                assertEquals("You're all caught up. No newer chapters yet.", state.toast?.text)
            }
        }
    }

    @Test
    fun `swiping back past the first chapter does nothing in any mode`() {
        for (mode in ChapterNavigationMode.entries) {
            runFlowTest(comic = paged(mode), opened = ChapterRef(SERIES, "c1")) {
                start()

                overscroll(forward = false, distance = 500.0)

                assertEquals("c1", chapterId, "$mode")
                assertNull(state.toast, "$mode")
            }
        }
    }

    @Test
    fun `a strip layout has no paged swipe`() =
        runFlowTest(comic = ComicReaderSettings(chapterNavigation = navigation(ChapterNavigationMode.Buttons))) {
            start()

            overscroll(forward = true, distance = 500.0)

            assertEquals("c2", chapterId)
        }

    @Test
    fun `a swipe that leaves a chapter finishes it`() =
        runFlowTest(comic = paged(ChapterNavigationMode.Buttons)) {
            start()

            overscroll(forward = true, distance = 90.0)

            assertEquals("c3", chapterId)
            assertTrue("read src:m1 c2" in fixture.readMarks.calls)
        }

    @Test
    fun `a swipe during a load is ignored by the session and does not skip a chapter`() {
        val release = gate()
        runFlowTest(
            comic = paged(ChapterNavigationMode.Buttons),
            configure = {
                val answer = pagesHandler
                pagesHandler = { manga, chapter, bypass ->
                    if (chapter == "c3") release.await()
                    answer(manga, chapter, bypass)
                }
            },
        ) {
            start()

            overscroll(forward = true, distance = 90.0)
            overscroll(forward = true, distance = 90.0)
            release.complete(Unit)
            settle()

            assertEquals("c3", chapterId)
            assertEquals(0, client.pagesCalls.count { it == "m1/c4" })
        }
    }
}
