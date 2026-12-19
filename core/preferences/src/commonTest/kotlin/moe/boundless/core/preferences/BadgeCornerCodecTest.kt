package moe.boundless.core.preferences

import moe.boundless.core.model.library.LibraryBadges
import moe.boundless.core.model.library.PosterBadgeCorner
import moe.boundless.core.model.library.PosterBadgeKind
import kotlin.test.Test
import kotlin.test.assertEquals

class BadgeCornerCodecTest {
    @Test
    fun `moved corners round trip in the order of the kinds`() {
        val corners = mapOf(PosterBadgeKind.Source to PosterBadgeCorner.TopRight, PosterBadgeKind.Pinned to PosterBadgeCorner.BottomRight)

        val text = BadgeCornerCodec.encode(corners)

        assertEquals("Pinned=BottomRight;Source=TopRight", text)
        assertEquals(corners, BadgeCornerCodec.decode(text))
    }

    @Test
    fun `nothing stored is nothing moved`() {
        assertEquals("", BadgeCornerCodec.encode(emptyMap()))
        assertEquals(emptyMap(), BadgeCornerCodec.decode(null))
        assertEquals(emptyMap(), BadgeCornerCodec.decode(""))
    }

    @Test
    fun `unknown names and pieces that are not a pair are dropped`() {
        val decoded = BadgeCornerCodec.decode("Pinned=Middle;Nope=TopLeft;Garbage;Source=TopRight;=;InLibrary=")

        assertEquals(mapOf(PosterBadgeKind.Source to PosterBadgeCorner.TopRight), decoded)
    }

    @Test
    fun `a corner equal to the default of its kind is not kept`() {
        val kind = PosterBadgeKind.Pinned

        assertEquals(emptyMap(), BadgeCornerCodec.decode("Pinned=${LibraryBadges.defaultCorner(kind).name}"))
    }
}
