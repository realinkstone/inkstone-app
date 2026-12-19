package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.PullDirection
import moe.boundless.core.model.reader.PullSensitivity
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.rules.ChapterTransitions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** A drag past an end of a novel through the real holder: each mode, the last chapter and the chapter that fits. */
class NovelEdgeTest {
    private fun nav(
        mode: ChapterNavigationMode,
        sensitivity: PullSensitivity = PullSensitivity.Normal,
    ) = ChapterNavigationSettings(mode = mode, pullSensitivity = sensitivity)

    private fun NovelRig.pull(
        direction: PullDirection,
        distance: Double,
    ) {
        send(ReaderEvent.PullReleased(direction, distance))
        settle()
    }

    private fun NovelRig.swipe(
        forward: Boolean,
        distance: Double,
    ) {
        send(ReaderEvent.PagedOverscroll(forward, distance))
        settle()
    }

    // Scrolling.

    @Test
    fun `Buttons ignores a pull on a scrolling novel`() =
        runNovelTest {
            start()
            scrolled(fraction = 1.0, scrollOffset = 1000.0)

            pull(PullDirection.Next, 500.0)
            pull(PullDirection.Previous, 500.0)

            assertEquals("c2", chapterId)
        }

    @Test
    fun `Pull opens the next chapter past the threshold and not before`() =
        runNovelTest(navigation = nav(ChapterNavigationMode.Pull)) {
            start()
            scrolled(fraction = 1.0, scrollOffset = 1000.0)

            pull(PullDirection.Next, 79.0)
            assertEquals("c2", chapterId)

            pull(PullDirection.Next, 80.0)
            assertEquals("c3", chapterId)
        }

    @Test
    fun `Pull toward the previous chapter backs into its end`() =
        runNovelTest(navigation = nav(ChapterNavigationMode.Pull)) {
            start()
            scrolled(fraction = 0.0, scrollOffset = 0.0)

            pull(PullDirection.Previous, 80.0)

            assertEquals("c1", chapterId)
            assertEquals(1.0, assertNotNull(text.landing).fraction)
        }

    @Test
    fun `Pull follows the sensitivity`() {
        runNovelTest(navigation = nav(ChapterNavigationMode.Pull, PullSensitivity.Light)) {
            start()
            scrolled(fraction = 1.0, scrollOffset = 1000.0)
            pull(PullDirection.Next, 56.0)
            assertEquals("c3", chapterId)
        }
        runNovelTest(navigation = nav(ChapterNavigationMode.Pull, PullSensitivity.Firm)) {
            start()
            scrolled(fraction = 1.0, scrollOffset = 1000.0)
            pull(PullDirection.Next, 119.0)
            assertEquals("c2", chapterId)
            pull(PullDirection.Next, 120.0)
            assertEquals("c3", chapterId)
        }
    }

    @Test
    fun `Pull toward a chapter that is not there does nothing`() {
        runNovelTest(navigation = nav(ChapterNavigationMode.Pull), opened = chapterRef("c5")) {
            start()
            scrolled(fraction = 1.0, scrollOffset = 1000.0)
            pull(PullDirection.Next, 300.0)
            assertEquals("c5", chapterId)
            assertNull(state.toast)
        }
        runNovelTest(navigation = nav(ChapterNavigationMode.Pull), opened = chapterRef("c1")) {
            start()
            scrolled(fraction = 0.0, scrollOffset = 0.0)
            pull(PullDirection.Previous, 300.0)
            assertEquals("c1", chapterId)
            assertNull(state.toast)
        }
    }

    @Test
    fun `a text that fits one screen can still be pulled`() =
        runNovelTest(navigation = nav(ChapterNavigationMode.Pull)) {
            start()
            fits()

            pull(PullDirection.Next, 90.0)

            assertEquals("c3", chapterId)
        }

    @Test
    fun `Auto Advance opens the next chapter on a drag past the end of twenty four`() =
        runNovelTest(navigation = nav(ChapterNavigationMode.AutoAdvance)) {
            start()
            scrolled(fraction = 0.5)

            pull(PullDirection.Next, 23.0)
            assertEquals("c2", chapterId)

            pull(PullDirection.Next, 24.0)
            assertEquals("c3", chapterId)
        }

    @Test
    fun `Auto Advance waits at the end for the countdown and then opens the next chapter`() =
        runNovelTest(navigation = nav(ChapterNavigationMode.AutoAdvance)) {
            start()
            scrolled(fraction = 1.0, scrollOffset = 1000.0)

            pull(PullDirection.Next, 0.0)
            assertEquals("c2", chapterId)
            assertEquals(ChapterTransitions.NOVEL_DWELL_MILLIS, assertNotNull(state.dwell).millis)

            advance(ChapterTransitions.NOVEL_DWELL_MILLIS - 1)
            assertEquals("c2", chapterId)

            advance(1)
            assertEquals("c3", chapterId)
            assertNull(state.dwell)
        }

    @Test
    fun `Infinite Scroll counts down at the end of a novel as Auto Advance does`() =
        runNovelTest(navigation = nav(ChapterNavigationMode.InfiniteScroll)) {
            start()
            scrolled(fraction = 1.0, scrollOffset = 1000.0)

            pull(PullDirection.Next, 0.0)
            assertNotNull(state.dwell)

            advance(ChapterTransitions.NOVEL_DWELL_MILLIS)
            assertEquals("c3", chapterId)
        }

    @Test
    fun `scrolling back from the end cancels the countdown and nothing opens`() =
        runNovelTest(navigation = nav(ChapterNavigationMode.AutoAdvance)) {
            start()
            scrolled(fraction = 1.0, scrollOffset = 1000.0)
            pull(PullDirection.Next, 0.0)
            assertNotNull(state.dwell)

            scrolled(fraction = 0.6, scrollOffset = 600.0)
            assertNull(state.dwell)

            advance(ChapterTransitions.NOVEL_DWELL_MILLIS * 2)
            assertEquals("c2", chapterId)
        }

    @Test
    fun `a second rest at the end does not restart the countdown`() =
        runNovelTest(navigation = nav(ChapterNavigationMode.AutoAdvance)) {
            start()
            scrolled(fraction = 1.0, scrollOffset = 1000.0)
            pull(PullDirection.Next, 0.0)
            val first = assertNotNull(state.dwell)

            advance(ChapterTransitions.NOVEL_DWELL_MILLIS / 2)
            pull(PullDirection.Next, 0.0)

            assertEquals(first, state.dwell)
        }

    @Test
    fun `a drag past the end opens the next chapter at once and clears the countdown`() =
        runNovelTest(navigation = nav(ChapterNavigationMode.AutoAdvance)) {
            start()
            scrolled(fraction = 1.0, scrollOffset = 1000.0)
            pull(PullDirection.Next, 0.0)
            assertNotNull(state.dwell)

            pull(PullDirection.Next, 40.0)

            assertEquals("c3", chapterId)
            assertNull(state.dwell)
        }

    @Test
    fun `Pull and Buttons never start a countdown`() {
        runNovelTest(navigation = nav(ChapterNavigationMode.Pull)) {
            start()
            scrolled(fraction = 1.0, scrollOffset = 1000.0)
            pull(PullDirection.Next, 0.0)
            assertNull(state.dwell)
        }
        runNovelTest {
            start()
            scrolled(fraction = 1.0, scrollOffset = 1000.0)
            pull(PullDirection.Next, 0.0)
            assertNull(state.dwell)
        }
    }

    @Test
    fun `Auto Advance does not turn a chapter when the drag stopped short of the end`() =
        runNovelTest(navigation = nav(ChapterNavigationMode.AutoAdvance)) {
            start()
            scrolled(fraction = 0.5)

            pull(PullDirection.Next, 0.0)

            assertEquals("c2", chapterId)
        }

    @Test
    fun `Auto Advance never goes back by a drag`() =
        runNovelTest(navigation = nav(ChapterNavigationMode.AutoAdvance)) {
            start()
            scrolled(fraction = 0.0, scrollOffset = 0.0)

            pull(PullDirection.Previous, 400.0)

            assertEquals("c2", chapterId)
        }

    @Test
    fun `Auto Advance advances a text that fits one screen`() =
        runNovelTest(navigation = nav(ChapterNavigationMode.AutoAdvance)) {
            start()
            fits()

            pull(PullDirection.Next, 30.0)

            assertEquals("c3", chapterId)
        }

    @Test
    fun `Infinite Scroll acts as Auto Advance in a novel`() =
        runNovelTest(navigation = nav(ChapterNavigationMode.InfiniteScroll)) {
            start()
            scrolled(fraction = 0.5)

            pull(PullDirection.Next, 24.0)

            assertEquals("c3", chapterId)
        }

    @Test
    fun `Auto Advance past the last chapter finishes it once however often it is dragged`() =
        runNovelTest(navigation = nav(ChapterNavigationMode.AutoAdvance), opened = chapterRef("c5")) {
            start()
            scrolled(fraction = 1.0, scrollOffset = 1000.0)

            pull(PullDirection.Next, 30.0)
            assertEquals(listOf("read src:m1 c5"), fixture.readMarks.calls)
            assertNotNull(state.toast)

            host.update { it.copy(toast = null) }
            pull(PullDirection.Next, 30.0)
            pull(PullDirection.Next, 30.0)

            assertEquals(listOf("read src:m1 c5"), fixture.readMarks.calls)
            assertNull(state.toast)
        }

    @Test
    fun `a paged novel ignores a scrolling pull and a scrolling novel ignores a paged swipe`() {
        runNovelTest(novel = PagedNovel, navigation = nav(ChapterNavigationMode.Pull)) {
            start()
            paged(page = 9, pageCount = 10, fraction = 0.9)
            pull(PullDirection.Next, 500.0)
            assertEquals("c2", chapterId)
        }
        runNovelTest(navigation = nav(ChapterNavigationMode.Pull)) {
            start()
            scrolled(fraction = 1.0, scrollOffset = 1000.0)
            swipe(forward = true, distance = 500.0)
            assertEquals("c2", chapterId)
        }
    }

    // Paged.

    @Test
    fun `Buttons turns a chapter on a firm swipe past the last page`() =
        runNovelTest(novel = PagedNovel) {
            start()
            paged(page = 9, pageCount = 10, fraction = 0.9)

            swipe(forward = true, distance = 70.0)
            assertEquals("c2", chapterId)

            swipe(forward = true, distance = 71.0)
            assertEquals("c3", chapterId)
        }

    @Test
    fun `Buttons backs into the end of the chapter before on a firm swipe past the first page`() =
        runNovelTest(novel = PagedNovel) {
            start()
            paged(page = 0, pageCount = 10, fraction = 0.0)

            swipe(forward = false, distance = 70.0)
            assertEquals("c2", chapterId)

            swipe(forward = false, distance = 71.0)
            assertEquals("c1", chapterId)
            assertEquals(1.0, assertNotNull(text.landing).fraction)
        }

    @Test
    fun `a swipe past the first page of the first chapter does nothing`() =
        runNovelTest(novel = PagedNovel, opened = chapterRef("c1")) {
            start()
            paged(page = 0, pageCount = 10, fraction = 0.0)

            swipe(forward = false, distance = 300.0)

            assertEquals("c1", chapterId)
            assertNull(state.toast)
        }

    @Test
    fun `Pull turns a chapter at the pull threshold either way`() =
        runNovelTest(novel = PagedNovel, navigation = nav(ChapterNavigationMode.Pull)) {
            start()
            paged(page = 9, pageCount = 10, fraction = 0.9)

            swipe(forward = true, distance = 79.0)
            assertEquals("c2", chapterId)
            swipe(forward = true, distance = 80.0)
            assertEquals("c3", chapterId)

            paged(page = 0, pageCount = 10, fraction = 0.0)
            swipe(forward = false, distance = 80.0)
            assertEquals("c2", chapterId)
        }

    @Test
    fun `Auto Advance turns a chapter on a light swipe forward and a firm one back`() =
        runNovelTest(novel = PagedNovel, navigation = nav(ChapterNavigationMode.AutoAdvance)) {
            start()
            paged(page = 9, pageCount = 10, fraction = 0.9)

            swipe(forward = true, distance = 24.0)
            assertEquals("c2", chapterId)
            swipe(forward = true, distance = 25.0)
            assertEquals("c3", chapterId)

            paged(page = 0, pageCount = 10, fraction = 0.0)
            swipe(forward = false, distance = 40.0)
            assertEquals("c3", chapterId)
            swipe(forward = false, distance = 71.0)
            assertEquals("c2", chapterId)
        }

    @Test
    fun `a one page chapter can be swiped to the next one`() =
        runNovelTest(novel = PagedNovel, navigation = nav(ChapterNavigationMode.AutoAdvance)) {
            start()
            paged(page = 0, pageCount = 1)

            swipe(forward = true, distance = 30.0)

            assertEquals("c3", chapterId)
        }

    @Test
    fun `a swipe past the last page of the last chapter finishes it`() =
        runNovelTest(novel = PagedNovel, opened = chapterRef("c5")) {
            start()
            paged(page = 9, pageCount = 10, fraction = 0.9)

            swipe(forward = true, distance = 100.0)

            assertEquals("c5", chapterId)
            assertEquals(listOf("read src:m1 c5"), fixture.readMarks.calls)
        }
}
