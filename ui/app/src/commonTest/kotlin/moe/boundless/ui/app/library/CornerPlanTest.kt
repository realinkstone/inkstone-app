package moe.boundless.ui.app.library

import moe.boundless.core.model.library.LibraryBadges
import moe.boundless.core.model.library.PosterBadgeCorner
import moe.boundless.core.model.library.PosterBadgeKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The corner rules of a cover: the settings decide, the stack lays out. */
class CornerPlanTest {
    private val defaults = LibraryBadges()

    @Test
    fun `every badge sits in the Flutter default corner until the reader moves it`() {
        val expected =
            mapOf(
                PosterBadgeKind.ReadingStatus to ChipCorner.TopStart,
                PosterBadgeKind.Pinned to ChipCorner.TopStart,
                PosterBadgeKind.DownloadedCount to ChipCorner.TopEnd,
                PosterBadgeKind.TrackerScore to ChipCorner.TopEnd,
                PosterBadgeKind.ContentRating to ChipCorner.BottomStart,
                PosterBadgeKind.Source to ChipCorner.BottomStart,
                PosterBadgeKind.NewChapters to ChipCorner.BottomEnd,
                PosterBadgeKind.UnreadCount to ChipCorner.BottomEnd,
                PosterBadgeKind.InLibrary to ChipCorner.BottomEnd,
            )

        assertEquals(PosterBadgeKind.entries.toSet(), expected.keys)
        for ((kind, corner) in expected) assertEquals(corner, CornerPlan.cornerOf(kind, defaults), kind.name)
    }

    @Test
    fun `a moved badge goes where the reader put it`() {
        val moved = defaults.withCorner(PosterBadgeKind.Source, PosterBadgeCorner.TopRight)

        assertEquals(ChipCorner.TopEnd, CornerPlan.cornerOf(PosterBadgeKind.Source, moved))
        assertEquals(ChipCorner.BottomStart, CornerPlan.cornerOf(PosterBadgeKind.ContentRating, moved))
    }

    @Test
    fun `left and right become start and end`() {
        assertEquals(ChipCorner.TopStart, CornerPlan.cornerOf(PosterBadgeCorner.TopLeft))
        assertEquals(ChipCorner.TopEnd, CornerPlan.cornerOf(PosterBadgeCorner.TopRight))
        assertEquals(ChipCorner.BottomStart, CornerPlan.cornerOf(PosterBadgeCorner.BottomLeft))
        assertEquals(ChipCorner.BottomEnd, CornerPlan.cornerOf(PosterBadgeCorner.BottomRight))
    }

    @Test
    fun `the selection check and the progress text have fixed corners`() {
        assertEquals(ChipCorner.TopEnd, CornerPlan.selection)
        assertEquals(ChipCorner.BottomStart, CornerPlan.readout)
    }

    @Test
    fun `the bottom corners ride over the bar and the compact title band`() {
        assertEquals(3f, CornerPlan.bottomLiftDp(hasProgressBar = true))
        assertEquals(0f, CornerPlan.bottomLiftDp(hasProgressBar = false))
        assertEquals(43f, CornerPlan.bottomLiftDp(hasProgressBar = true, bandDp = 40f))
        assertEquals(40f, CornerPlan.bottomLiftDp(hasProgressBar = false, bandDp = 40f))
    }

    @Test
    fun `a progress ring rides over the chips only when one sits in a bottom corner`() {
        assertTrue(CornerPlan.hasBottomChips(listOf(PosterBadgeKind.NewChapters), defaults))
        assertFalse(CornerPlan.hasBottomChips(listOf(PosterBadgeKind.ReadingStatus, PosterBadgeKind.DownloadedCount), defaults))
        assertFalse(CornerPlan.hasBottomChips(emptyList(), defaults))
        val moved = defaults.withCorner(PosterBadgeKind.Pinned, PosterBadgeCorner.BottomLeft)
        assertTrue(CornerPlan.hasBottomChips(listOf(PosterBadgeKind.Pinned), moved))
    }
}
