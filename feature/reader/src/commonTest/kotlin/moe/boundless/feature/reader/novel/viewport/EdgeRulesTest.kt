package moe.boundless.feature.reader.novel.viewport

import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.PullSensitivity
import moe.boundless.feature.reader.session.StepCause
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The thresholds of a drag past an end of a novel for each mode, as pure arithmetic. */
class EdgeRulesTest {
    private fun nav(
        mode: ChapterNavigationMode,
        sensitivity: PullSensitivity = PullSensitivity.Normal,
    ) = ChapterNavigationSettings(mode = mode, pullSensitivity = sensitivity)

    private fun scrolled(
        nav: ChapterNavigationSettings,
        forward: Boolean = true,
        distance: Double,
        rested: Boolean = false,
        hasNext: Boolean = true,
        hasPrevious: Boolean = true,
    ): StepCause? = EdgeRules.scrolled(nav, forward, distance, rested, hasNext, hasPrevious)

    private fun paged(
        nav: ChapterNavigationSettings,
        forward: Boolean = true,
        distance: Double,
        hasNext: Boolean = true,
        hasPrevious: Boolean = true,
    ): StepCause? = EdgeRules.paged(nav, forward, distance, hasNext, hasPrevious)

    @Test
    fun `a scrolling novel in Buttons never turns a chapter by a drag`() {
        val buttons = nav(ChapterNavigationMode.Buttons)

        assertNull(scrolled(buttons, distance = 500.0))
        assertNull(scrolled(buttons, forward = false, distance = 500.0))
        assertNull(scrolled(buttons, distance = 0.0, rested = true))
    }

    @Test
    fun `a scrolling novel in Pull opens the neighbour at the threshold of the sensitivity`() {
        assertNull(scrolled(nav(ChapterNavigationMode.Pull), distance = 79.9))
        assertEquals(StepCause.Pull, scrolled(nav(ChapterNavigationMode.Pull), distance = 80.0))
        assertEquals(StepCause.Pull, scrolled(nav(ChapterNavigationMode.Pull), forward = false, distance = 80.0))
        assertNull(scrolled(nav(ChapterNavigationMode.Pull, PullSensitivity.Light), distance = 55.0))
        assertEquals(StepCause.Pull, scrolled(nav(ChapterNavigationMode.Pull, PullSensitivity.Light), distance = 56.0))
        assertNull(scrolled(nav(ChapterNavigationMode.Pull, PullSensitivity.Firm), distance = 119.0))
        assertEquals(StepCause.Pull, scrolled(nav(ChapterNavigationMode.Pull, PullSensitivity.Firm), distance = 120.0))
    }

    @Test
    fun `a scrolling novel in Pull needs the neighbour to exist`() {
        val pull = nav(ChapterNavigationMode.Pull)

        assertNull(scrolled(pull, distance = 200.0, hasNext = false))
        assertNull(scrolled(pull, forward = false, distance = 200.0, hasPrevious = false))
        assertEquals(StepCause.Pull, scrolled(pull, distance = 200.0, hasPrevious = false))
    }

    @Test
    fun `a rest at the end is not a pull`() {
        assertNull(scrolled(nav(ChapterNavigationMode.Pull), distance = 0.0, rested = true))
    }

    @Test
    fun `Auto Advance goes forward on a light drag or a rest at the end`() {
        for (mode in listOf(ChapterNavigationMode.AutoAdvance, ChapterNavigationMode.InfiniteScroll)) {
            val auto = nav(mode)
            assertNull(scrolled(auto, distance = 23.9), "$mode")
            assertEquals(StepCause.AutoAdvance, scrolled(auto, distance = 24.0), "$mode")
            assertEquals(StepCause.AutoAdvance, scrolled(auto, distance = 0.0, rested = true), "$mode")
            assertNull(scrolled(auto, forward = false, distance = 500.0), "$mode going back")
            assertNull(scrolled(auto, forward = false, distance = 0.0, rested = true), "$mode going back")
        }
    }

    @Test
    fun `Auto Advance past the last chapter still asks and that finishes it`() {
        assertEquals(StepCause.AutoAdvance, scrolled(nav(ChapterNavigationMode.AutoAdvance), distance = 30.0, hasNext = false))
    }

    @Test
    fun `a paged swipe in Buttons must go past the firm seventy`() {
        val buttons = nav(ChapterNavigationMode.Buttons)

        assertNull(paged(buttons, distance = 70.0))
        assertEquals(StepCause.Pull, paged(buttons, distance = 70.1))
        assertNull(paged(buttons, forward = false, distance = 70.0))
        assertEquals(StepCause.Pull, paged(buttons, forward = false, distance = 70.1))
    }

    @Test
    fun `a paged swipe back needs a chapter before and forward past the last chapter still finishes it`() {
        val buttons = nav(ChapterNavigationMode.Buttons)

        assertNull(paged(buttons, forward = false, distance = 200.0, hasPrevious = false))
        assertEquals(StepCause.Pull, paged(buttons, distance = 200.0, hasNext = false))
    }

    @Test
    fun `a paged swipe in Pull opens the neighbour at the threshold`() {
        val pull = nav(ChapterNavigationMode.Pull)

        assertNull(paged(pull, distance = 79.9))
        assertEquals(StepCause.Pull, paged(pull, distance = 80.0))
        assertNull(paged(pull, forward = false, distance = 79.9))
        assertEquals(StepCause.Pull, paged(pull, forward = false, distance = 80.0))
        assertNull(paged(pull, forward = false, distance = 200.0, hasPrevious = false))
    }

    @Test
    fun `a paged swipe in Pull past the last chapter needs more than the threshold to finish it`() {
        val pull = nav(ChapterNavigationMode.Pull)

        assertNull(paged(pull, distance = 80.0, hasNext = false))
        assertEquals(StepCause.Pull, paged(pull, distance = 80.1, hasNext = false))
    }

    @Test
    fun `a paged swipe in Auto Advance goes forward lightly and back firmly`() {
        for (mode in listOf(ChapterNavigationMode.AutoAdvance, ChapterNavigationMode.InfiniteScroll)) {
            val auto = nav(mode)
            assertNull(paged(auto, distance = 24.0), "$mode")
            assertEquals(StepCause.AutoAdvance, paged(auto, distance = 24.1), "$mode")
            assertNull(paged(auto, forward = false, distance = 70.0), "$mode")
            assertEquals(StepCause.Pull, paged(auto, forward = false, distance = 70.1), "$mode")
        }
    }
}
