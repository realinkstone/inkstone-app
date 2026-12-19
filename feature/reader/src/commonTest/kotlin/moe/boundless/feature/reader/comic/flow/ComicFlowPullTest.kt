package moe.boundless.feature.reader.comic.flow

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.PullDirection
import moe.boundless.core.model.reader.PullSensitivity
import moe.boundless.feature.reader.SERIES
import moe.boundless.feature.reader.readState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pull: a drag past an end, let go past the threshold of the sensitivity, toward a chapter that exists (design 8.3). */
class ComicFlowPullTest {
    private fun pulling(sensitivity: PullSensitivity = PullSensitivity.Normal) =
        ComicReaderSettings(chapterNavigation = navigation(ChapterNavigationMode.Pull, sensitivity, preload = false))

    private val thresholds = listOf(PullSensitivity.Light to 56.0, PullSensitivity.Normal to 80.0, PullSensitivity.Firm to 120.0)

    @Test
    fun `each sensitivity opens the next chapter at its threshold and not a point below it`() {
        for ((sensitivity, threshold) in thresholds) {
            runFlowTest(comic = pulling(sensitivity)) {
                start()

                pull(PullDirection.Next, threshold - 1)
                assertEquals("c2", chapterId, "${sensitivity.name} below")

                pull(PullDirection.Next, threshold)
                assertEquals("c3", chapterId, "${sensitivity.name} at")
            }
        }
    }

    @Test
    fun `a pull the other way opens the previous chapter at the same thresholds`() {
        for ((sensitivity, threshold) in thresholds) {
            runFlowTest(comic = pulling(sensitivity)) {
                start()

                pull(PullDirection.Previous, threshold - 1)
                assertEquals("c2", chapterId, "${sensitivity.name} below")

                pull(PullDirection.Previous, threshold)
                assertEquals("c1", chapterId, "${sensitivity.name} at")
            }
        }
    }

    @Test
    fun `a pull that opens light does not open firm and normal is the distance from before the setting existed`() {
        runFlowTest(comic = pulling(PullSensitivity.Light)) {
            start()
            pull(PullDirection.Next, 60.0)
            assertEquals("c3", chapterId)
        }
        runFlowTest(comic = pulling(PullSensitivity.Firm)) {
            start()
            pull(PullDirection.Next, 60.0)
            assertEquals("c2", chapterId)
        }
        assertEquals(80.0, ChapterNavigationSettings().pullThreshold)
    }

    @Test
    fun `a pull far past the threshold opens one chapter`() =
        runFlowTest(comic = pulling()) {
            start()

            pull(PullDirection.Next, 600.0)

            assertEquals("c3", chapterId)
            assertEquals(1, client.pagesCalls.count { it == "m1/c3" })
        }

    @Test
    fun `a cancelled or empty drag opens nothing`() =
        runFlowTest(comic = pulling()) {
            start()

            pull(PullDirection.Next, 0.0)
            pull(PullDirection.Previous, 0.0)
            pull(PullDirection.Next, Double.NaN)

            assertEquals("c2", chapterId)
            assertNull(state.toast)
            assertTrue(fixture.readMarks.calls.isEmpty())
        }

    @Test
    fun `the distance counts by its size whichever way the renderer signs it`() =
        runFlowTest(comic = pulling()) {
            start()

            pull(PullDirection.Previous, -80.0)

            assertEquals("c1", chapterId)
        }

    @Test
    fun `a pull toward a missing chapter does nothing and says nothing`() {
        runFlowTest(comic = pulling(), opened = ChapterRef(SERIES, "c1")) {
            start()

            pull(PullDirection.Previous, 500.0)

            assertEquals("c1", chapterId)
            assertNull(state.toast)
        }
        runFlowTest(comic = pulling(), opened = ChapterRef(SERIES, "c5")) {
            start()

            pull(PullDirection.Next, 500.0)

            assertEquals("c5", chapterId)
            assertNull(state.toast)
            assertTrue(fixture.readMarks.calls.isEmpty(), "a pull past the last chapter does not finish it")
        }
    }

    @Test
    fun `the other modes ignore a pull`() {
        val others = listOf(ChapterNavigationMode.Buttons, ChapterNavigationMode.AutoAdvance, ChapterNavigationMode.InfiniteScroll)
        for (mode in others) {
            runFlowTest(comic = ComicReaderSettings(chapterNavigation = navigation(mode, preload = false))) {
                start()

                pull(PullDirection.Next, 500.0)
                pull(PullDirection.Previous, 500.0)

                assertEquals("c2", chapterId, "$mode")
            }
        }
    }

    @Test
    fun `a pull finishes the chapter it leaves and opens the one the skip rule names`() =
        runFlowTest(
            comic =
                ComicReaderSettings(chapterNavigation = navigation(ChapterNavigationMode.Pull, skipRead = true, preload = false)),
        ) {
            start()
            fixture.readMarks.set(SERIES, readState("c3"))

            pull(PullDirection.Next, 80.0)

            assertEquals("c4", chapterId)
            assertTrue("read src:m1 c2" in fixture.readMarks.calls)
        }

    @Test
    fun `a pull is judged the same on a paged layout`() =
        runFlowTest(comic = pulling().copy(readingMode = ComicReadingMode.PagedRtl)) {
            start()

            pull(PullDirection.Next, 79.0)
            assertEquals("c2", chapterId)

            pull(PullDirection.Next, 80.0)
            assertEquals("c3", chapterId)
        }
}
