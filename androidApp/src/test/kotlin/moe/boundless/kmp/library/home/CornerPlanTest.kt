package moe.boundless.kmp.library.home

import moe.boundless.core.model.library.LibraryBadges
import moe.boundless.core.model.library.PosterBadgeCorner
import moe.boundless.core.model.library.PosterBadgeKind
import moe.boundless.kmp.ui.panel.BadgeCorner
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
                PosterBadgeKind.ReadingStatus to BadgeCorner.TopStart,
                PosterBadgeKind.Pinned to BadgeCorner.TopStart,
                PosterBadgeKind.DownloadedCount to BadgeCorner.TopEnd,
                PosterBadgeKind.TrackerScore to BadgeCorner.TopEnd,
                PosterBadgeKind.ContentRating to BadgeCorner.BottomStart,
                PosterBadgeKind.Source to BadgeCorner.BottomStart,
                PosterBadgeKind.NewChapters to BadgeCorner.BottomEnd,
                PosterBadgeKind.UnreadCount to BadgeCorner.BottomEnd,
                PosterBadgeKind.InLibrary to BadgeCorner.BottomEnd,
            )

        assertEquals(PosterBadgeKind.entries.toSet(), expected.keys)
        for ((kind, corner) in expected) assertEquals(corner, CornerPlan.cornerOf(kind, defaults), kind.name)
    }

    @Test
    fun `a moved badge goes where the reader put it`() {
        val moved = defaults.withCorner(PosterBadgeKind.Source, PosterBadgeCorner.TopRight)

        assertEquals(BadgeCorner.TopEnd, CornerPlan.cornerOf(PosterBadgeKind.Source, moved))
        assertEquals(BadgeCorner.BottomStart, CornerPlan.cornerOf(PosterBadgeKind.ContentRating, moved))
    }

    @Test
    fun `left and right become start and end`() {
        assertEquals(BadgeCorner.TopStart, CornerPlan.cornerOf(PosterBadgeCorner.TopLeft))
        assertEquals(BadgeCorner.TopEnd, CornerPlan.cornerOf(PosterBadgeCorner.TopRight))
        assertEquals(BadgeCorner.BottomStart, CornerPlan.cornerOf(PosterBadgeCorner.BottomLeft))
        assertEquals(BadgeCorner.BottomEnd, CornerPlan.cornerOf(PosterBadgeCorner.BottomRight))
    }

    @Test
    fun `the selection check and the progress text have fixed corners`() {
        assertEquals(BadgeCorner.TopEnd, CornerPlan.selection)
        assertEquals(BadgeCorner.BottomStart, CornerPlan.readout)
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
