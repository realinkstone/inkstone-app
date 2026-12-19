package moe.boundless.core.model.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PullOrbTest {
    private fun state(
        direction: PullDirection = PullDirection.Next,
        armed: Boolean = false,
    ) = ChapterPullState(direction, 0.5, armed)

    @Test
    fun `the orb starts as a circle and ends as a pill`() {
        assertEquals(PullOrb.COLLAPSED, PullOrb.width(0.0))
        assertEquals(PullOrb.EXPANDED, PullOrb.width(1.0))
    }

    @Test
    fun `a pull outside zero to one is held to the ends`() {
        assertEquals(PullOrb.COLLAPSED, PullOrb.width(-3.0))
        assertEquals(PullOrb.EXPANDED, PullOrb.width(7.0))
    }

    @Test
    fun `the orb opens quickly at first so the first inch already grows`() {
        val half = PullOrb.width(0.5)
        val middle = (PullOrb.COLLAPSED + PullOrb.EXPANDED) / 2
        assertTrue(half > middle, "half way is $half and the middle is $middle")
        assertTrue(PullOrb.width(0.25) > PullOrb.COLLAPSED + 40)
    }

    @Test
    fun `the width never shrinks as the pull grows`() {
        var last = 0.0
        for (step in 0..100) {
            val width = PullOrb.width(step / 100.0)
            assertTrue(width >= last, "shrank at $step")
            last = width
        }
    }

    @Test
    fun `the words come in late and are whole by the time the orb is mostly open`() {
        assertEquals(0.0, PullOrb.labelOpacity(0.2))
        assertEquals(0.0, PullOrb.labelOpacity(0.38))
        assertEquals(1.0, PullOrb.labelOpacity(0.82))
        assertEquals(1.0, PullOrb.labelOpacity(1.0))
        assertTrue(PullOrb.labelOpacity(0.6) in 0.3..0.7)
    }

    @Test
    fun `the caption names the way and says release once armed`() {
        assertEquals("Next chapter", PullToChange.caption(state()))
        assertEquals("Previous chapter", PullToChange.caption(state(PullDirection.Previous)))
        assertEquals("Release to open", PullToChange.caption(state(armed = true)))
        assertEquals("Release to open", PullToChange.caption(state(PullDirection.Previous, armed = true)))
    }

    @Test
    fun `the title is the chapter's name or the plain words`() {
        assertEquals("Chapter 31", PullToChange.title(state(), "Chapter 31"))
        assertEquals("Next chapter", PullToChange.title(state(), null))
        assertEquals("Next chapter", PullToChange.title(state(), ""))
        assertEquals("Previous chapter", PullToChange.title(state(PullDirection.Previous), null))
    }
}
