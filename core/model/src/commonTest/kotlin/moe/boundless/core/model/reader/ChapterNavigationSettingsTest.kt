package moe.boundless.core.model.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The cases of `chapter_navigation_settings_test` that are about the value, not about its storage. */
class ChapterNavigationSettingsTest {
    @Test
    fun `the defaults equal what every reader did before`() {
        val nav = ChapterNavigationSettings()

        assertEquals(ChapterNavigationMode.Buttons, nav.mode)
        assertEquals(PullSensitivity.Normal, nav.pullSensitivity)
        assertTrue(nav.pullHaptics)
        assertTrue(nav.preloadNextChapter)
        assertFalse(nav.skipReadChapters)
    }

    @Test
    fun `Normal is the pull distance the long strip always used`() {
        assertEquals(80.0, ChapterNavigationSettings().pullThreshold)
        assertEquals(56.0, PullSensitivity.Light.threshold)
        assertEquals(120.0, PullSensitivity.Firm.threshold)
    }

    @Test
    fun `each mode answers only to itself`() {
        for (mode in ChapterNavigationMode.entries) {
            val nav = ChapterNavigationSettings(mode = mode)
            assertEquals(mode == ChapterNavigationMode.Buttons, nav.isButtons)
            assertEquals(mode == ChapterNavigationMode.Pull, nav.isPull)
            assertEquals(mode == ChapterNavigationMode.AutoAdvance, nav.isAuto)
            assertEquals(mode == ChapterNavigationMode.InfiniteScroll, nav.isInfinite)
            assertEquals(mode == ChapterNavigationMode.AutoAdvance || mode == ChapterNavigationMode.InfiniteScroll, nav.advancesByItself)
        }
    }

    @Test
    fun `preloading follows its toggle except in Infinite Scroll`() {
        assertTrue(ChapterNavigationSettings(mode = ChapterNavigationMode.Pull).preloadsNext)
        assertFalse(ChapterNavigationSettings(mode = ChapterNavigationMode.Pull, preloadNextChapter = false).preloadsNext)
        assertFalse(ChapterNavigationSettings(mode = ChapterNavigationMode.InfiniteScroll).preloadsNext)
    }

    @Test
    fun `a pull is armed at the threshold and progress stops at 1`() {
        val nav = ChapterNavigationSettings(mode = ChapterNavigationMode.Pull)

        assertFalse(nav.pullArmed(79.9))
        assertTrue(nav.pullArmed(80.0))
        assertEquals(0.5, nav.pullProgress(40.0))
        assertEquals(1.0, nav.pullProgress(500.0))
        assertEquals(0.0, nav.pullProgress(-3.0))
    }

    @Test
    fun `Manual with the pull toggle on is Pull and with it off is Buttons`() {
        assertEquals(ChapterNavigationMode.Pull, ChapterNavigationSettings.legacyMode(ChapterTransitionMode.Manual, true))
        assertEquals(ChapterNavigationMode.Buttons, ChapterNavigationSettings.legacyMode(ChapterTransitionMode.Manual, false))
    }

    @Test
    fun `Auto Advance and Infinite Scroll keep their names`() {
        assertEquals(ChapterNavigationMode.AutoAdvance, ChapterNavigationSettings.legacyMode(ChapterTransitionMode.AutoAdvance, true))
        assertEquals(
            ChapterNavigationMode.InfiniteScroll,
            ChapterNavigationSettings.legacyMode(ChapterTransitionMode.InfiniteScroll, false),
        )
    }

    @Test
    fun `the old transition follows the mode and keeps Pull on Manual`() {
        assertEquals(ChapterTransitionMode.Manual, ChapterNavigationSettings(mode = ChapterNavigationMode.Pull).legacyTransition)
        assertEquals(ChapterTransitionMode.Manual, ChapterNavigationSettings().legacyTransition)
        val pull = ChapterNavigationSettings(mode = ChapterNavigationMode.Pull)
        assertEquals(ChapterNavigationMode.Pull, pull.withLegacyTransition(ChapterTransitionMode.Manual).mode)
        assertEquals(ChapterNavigationMode.AutoAdvance, pull.withLegacyTransition(ChapterTransitionMode.AutoAdvance).mode)
    }

    @Test
    fun `the old pull toggle does nothing outside Manual`() {
        val auto = ChapterNavigationSettings(mode = ChapterNavigationMode.AutoAdvance)
        assertEquals(auto, auto.withLegacyPull(true))
        assertEquals(ChapterNavigationMode.Pull, ChapterNavigationSettings().withLegacyPull(true).mode)
        assertEquals(ChapterNavigationMode.Buttons, ChapterNavigationSettings(mode = ChapterNavigationMode.Pull).withLegacyPull(false).mode)
    }

    private fun read(vararg flags: Boolean): (Int) -> Boolean = { flags[it] }

    @Test
    fun `without skipping the step is the plain neighbour`() {
        val nav = ChapterNavigationSettings()

        assertEquals(3, nav.stepIndex(2, 6, true, read(false, false, false, false, false, false)))
        assertEquals(1, nav.stepIndex(2, 6, false, read(false, false, false, false, false, false)))
    }

    @Test
    fun `there is nothing past either end`() {
        val nav = ChapterNavigationSettings(skipReadChapters = true)

        assertNull(nav.stepIndex(5, 6, true, read(false, false, false, false, false, false)))
        assertNull(nav.stepIndex(0, 6, false, read(false, false, false, false, false, false)))
    }

    @Test
    fun `skipping jumps to the first unread chapter that way`() {
        val nav = ChapterNavigationSettings(skipReadChapters = true)
        val isRead = read(true, true, true, true, false, false)

        assertEquals(4, nav.stepIndex(2, 6, true, isRead))
        assertEquals(5, nav.stepIndex(4, 6, true, isRead))
    }

    @Test
    fun `when every chapter that way is read the neighbour opens`() {
        val nav = ChapterNavigationSettings(skipReadChapters = true)
        val isRead = read(false, false, true, true, true, true)

        assertEquals(3, nav.stepIndex(2, 6, true, isRead))
    }

    @Test
    fun `a short view still pulls in every mode but Buttons`() {
        for (mode in ChapterNavigationMode.entries) {
            val nav = ChapterNavigationSettings(mode = mode)
            assertEquals(mode != ChapterNavigationMode.Buttons, nav.overscrollsShortContent(strip = false), mode.name)
        }
    }

    @Test
    fun `a long strip drags past its ends in Buttons mode too as the Flutter strip does`() {
        assertTrue(ChapterNavigationSettings().overscrollsShortContent(strip = true))
    }
}
