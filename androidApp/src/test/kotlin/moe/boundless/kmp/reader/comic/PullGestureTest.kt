package moe.boundless.kmp.reader.comic

import androidx.recyclerview.widget.RecyclerView
import moe.boundless.core.model.reader.ChapterNavigationMode
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.PullDirection
import moe.boundless.core.model.reader.PullSensitivity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PullGestureTest {
    private val pull = ChapterNavigationSettings(mode = ChapterNavigationMode.Pull, pullSensitivity = PullSensitivity.Normal)

    private fun gesture(
        navigation: ChapterNavigationSettings = pull,
        canPrevious: Boolean = true,
        canNext: Boolean = true,
    ) = PullGesture().apply { configure(navigation, canPrevious, canNext) }

    @Test
    fun `a graze of the end shows nothing`() {
        val g = gesture()
        assertNull(g.update(PullDirection.Next, 10.0).state)
    }

    @Test
    fun `the hint shows after 16 dp and grows toward the threshold`() {
        val g = gesture()
        val state = assertNotNull(g.update(PullDirection.Next, 40.0).state)
        assertEquals(PullDirection.Next, state.direction)
        assertEquals(0.5, state.progress)
        assertFalse(state.armed)
    }

    @Test
    fun `the hint reads pull and then release for the chapter`() {
        val g = gesture()
        val early = assertNotNull(g.update(PullDirection.Next, 30.0).state)
        assertEquals("Pull for Chapter 31", PullGesture.text(early, "Chapter 31"))
        val armed = assertNotNull(g.update(PullDirection.Next, 85.0).state)
        assertEquals("Release for Chapter 31", PullGesture.text(armed, "Chapter 31"))
    }

    @Test
    fun `a missing label reads as the next or the previous chapter`() {
        val g = gesture()
        val next = assertNotNull(g.update(PullDirection.Next, 30.0).state)
        assertEquals("Pull for next chapter", PullGesture.text(next, null))
        val previous = assertNotNull(g.update(PullDirection.Previous, 30.0).state)
        assertEquals("Pull for previous chapter", PullGesture.text(previous, null))
    }

    @Test
    fun `arming is reported once`() {
        val g = gesture()
        assertFalse(g.update(PullDirection.Next, 60.0).justArmed)
        assertTrue(g.update(PullDirection.Next, 80.0).justArmed)
        assertFalse(g.update(PullDirection.Next, 95.0).justArmed)
    }

    @Test
    fun `the tick needs the setting a device that can tick and a finger on glass`() {
        val g = gesture()
        val armed = g.update(PullDirection.Next, 90.0)
        assertTrue(PullGesture.tick(armed, pull, hapticsAvailable = true, touch = true))
        assertFalse(PullGesture.tick(armed, pull, hapticsAvailable = true, touch = false))
        assertFalse(PullGesture.tick(armed, pull, hapticsAvailable = false, touch = true))
        assertFalse(PullGesture.tick(armed, pull.copy(pullHaptics = false), hapticsAvailable = true, touch = true))
    }

    @Test
    fun `the tick is for the moment of arming only`() {
        val g = gesture()
        g.update(PullDirection.Next, 90.0)
        val later = g.update(PullDirection.Next, 100.0)
        assertFalse(PullGesture.tick(later, pull, hapticsAvailable = true, touch = true))
    }

    @Test
    fun `letting go past the threshold opens the neighbour once`() {
        val g = gesture()
        g.update(PullDirection.Next, 95.0)
        val end = g.finish()
        assertEquals(PullDirection.Next, end.armed)
        assertEquals(95.0, end.distance)
        val again = g.finish()
        assertNull(again.armed)
        assertEquals(0.0, again.distance)
    }

    @Test
    fun `letting go short of the threshold opens nothing`() {
        val g = gesture()
        g.update(PullDirection.Previous, 50.0)
        val end = g.finish()
        assertNull(end.armed)
        assertEquals(PullDirection.Previous, end.direction)
        assertEquals(50.0, end.distance)
    }

    @Test
    fun `the threshold follows the sensitivity`() {
        val firm = gesture(pull.copy(pullSensitivity = PullSensitivity.Firm))
        assertFalse(firm.update(PullDirection.Next, 100.0).justArmed)
        assertTrue(firm.update(PullDirection.Next, 120.0).justArmed)
        val light = gesture(pull.copy(pullSensitivity = PullSensitivity.Light))
        assertTrue(light.update(PullDirection.Next, 56.0).justArmed)
    }

    @Test
    fun `no chapter that way means no hint and no release`() {
        val g = gesture(canNext = false)
        assertNull(g.update(PullDirection.Next, 100.0).state)
        assertNull(g.finish().armed)
        val previous = gesture(canPrevious = false)
        assertNull(previous.update(PullDirection.Previous, 100.0).state)
    }

    @Test
    fun `outside Pull the drag is measured and nothing opens`() {
        val buttons = gesture(ChapterNavigationSettings(mode = ChapterNavigationMode.Buttons))
        assertNull(buttons.update(PullDirection.Next, 200.0).state)
        val end = buttons.finish()
        assertNull(end.armed)
        assertEquals(PullDirection.Next, end.direction)
        assertEquals(200.0, end.distance)
    }

    @Test
    fun `a drag given back shrinks the hint`() {
        val g = gesture()
        assertNotNull(g.update(PullDirection.Next, 60.0).state)
        assertNull(g.update(PullDirection.Next, 0.0).state)
        assertNull(g.finish().direction)
    }

    @Test
    fun `a cancelled drag starts over`() {
        val g = gesture()
        g.update(PullDirection.Next, 95.0)
        g.cancel()
        val end = g.finish()
        assertNull(end.armed)
        assertEquals(0.0, end.distance)
    }

    @Test
    fun `a signed distance is positive toward the next chapter`() {
        assertEquals(30.0, PullGesture.signed(PullDirection.Next, 30.0))
        assertEquals(-30.0, PullGesture.signed(PullDirection.Previous, 30.0))
    }

    @Test
    fun `a vertical list is pulled past its top for the previous chapter`() {
        assertEquals(
            PullDirection.Previous,
            PullEdges.direction(RecyclerView.EdgeEffectFactory.DIRECTION_TOP, vertical = true, reverse = false),
        )
        assertEquals(
            PullDirection.Next,
            PullEdges.direction(RecyclerView.EdgeEffectFactory.DIRECTION_BOTTOM, vertical = true, reverse = false),
        )
    }

    @Test
    fun `a horizontal list is pulled past its left for the previous chapter`() {
        assertEquals(
            PullDirection.Previous,
            PullEdges.direction(RecyclerView.EdgeEffectFactory.DIRECTION_LEFT, vertical = false, reverse = false),
        )
        assertEquals(
            PullDirection.Next,
            PullEdges.direction(RecyclerView.EdgeEffectFactory.DIRECTION_RIGHT, vertical = false, reverse = false),
        )
    }

    @Test
    fun `a right to left list swaps its two sides`() {
        assertEquals(
            PullDirection.Next,
            PullEdges.direction(RecyclerView.EdgeEffectFactory.DIRECTION_LEFT, vertical = false, reverse = true),
        )
        assertEquals(
            PullDirection.Previous,
            PullEdges.direction(RecyclerView.EdgeEffectFactory.DIRECTION_RIGHT, vertical = false, reverse = true),
        )
    }

    @Test
    fun `a reversed flag does not touch a vertical list`() {
        assertEquals(
            PullDirection.Previous,
            PullEdges.direction(RecyclerView.EdgeEffectFactory.DIRECTION_TOP, vertical = true, reverse = true),
        )
    }

    @Test
    fun `the next drag after a release shows its hint again`() {
        val g = gesture()
        g.update(PullDirection.Next, 95.0)
        g.finish()
        val state = g.update(PullDirection.Next, 40.0).state
        assertNotNull(state)
    }
}
