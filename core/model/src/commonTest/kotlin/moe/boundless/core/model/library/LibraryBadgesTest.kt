package moe.boundless.core.model.library

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibraryBadgesTest {
    @Test
    fun `every kind has the corner the Flutter table gives it`() {
        val expected =
            mapOf(
                PosterBadgeKind.ReadingStatus to PosterBadgeCorner.TopLeft,
                PosterBadgeKind.DownloadedCount to PosterBadgeCorner.TopRight,
                PosterBadgeKind.ContentRating to PosterBadgeCorner.BottomLeft,
                PosterBadgeKind.NewChapters to PosterBadgeCorner.BottomRight,
                PosterBadgeKind.UnreadCount to PosterBadgeCorner.BottomRight,
                PosterBadgeKind.Pinned to PosterBadgeCorner.TopLeft,
                PosterBadgeKind.TrackerScore to PosterBadgeCorner.TopRight,
                PosterBadgeKind.Source to PosterBadgeCorner.BottomLeft,
                PosterBadgeKind.InLibrary to PosterBadgeCorner.BottomRight,
            )

        assertEquals(PosterBadgeKind.entries.toSet(), expected.keys)
        for ((kind, corner) in expected) assertEquals(corner, LibraryBadges().cornerOf(kind), kind.name)
    }

    @Test
    fun `moving a badge back to its default forgets the choice`() {
        val moved = LibraryBadges().withCorner(PosterBadgeKind.Pinned, PosterBadgeCorner.BottomRight)
        assertTrue(moved.hasCustomCorners)
        assertEquals(PosterBadgeCorner.BottomRight, moved.cornerOf(PosterBadgeKind.Pinned))

        val back = moved.withCorner(PosterBadgeKind.Pinned, PosterBadgeCorner.TopLeft)

        assertFalse(back.hasCustomCorners)
    }

    @Test
    fun `a switch is set and read by kind and the pin has none`() {
        for (kind in PosterBadgeKind.entries - PosterBadgeKind.Pinned) {
            val off = LibraryBadges().withOn(kind, false)
            val on = off.withOn(kind, true)
            assertFalse(off.isOn(kind), kind.name)
            assertTrue(on.isOn(kind), kind.name)
        }
        assertTrue(LibraryBadges().withOn(PosterBadgeKind.Pinned, false).isOn(PosterBadgeKind.Pinned))
    }

    @Test
    fun `new and unread share a corner by default and stop when one moves`() {
        assertTrue(LibraryBadges().unreadSharesCornerWithNew())
        assertFalse(LibraryBadges().withCorner(PosterBadgeKind.UnreadCount, PosterBadgeCorner.TopLeft).unreadSharesCornerWithNew())
    }

    @Test
    fun `the Browse grid scale is held to its range`() {
        assertEquals(LibrarySettings.MIN_BROWSE_SCALE, LibrarySettings.clampBrowseScale(0.1f))
        assertEquals(LibrarySettings.MAX_BROWSE_SCALE, LibrarySettings.clampBrowseScale(4f))
        assertEquals(1.2f, LibrarySettings.clampBrowseScale(1.2f))
        assertEquals(LibrarySettings.DEFAULT_BROWSE_SCALE, LibrarySettings.clampBrowseScale(Float.NaN))
    }
}
