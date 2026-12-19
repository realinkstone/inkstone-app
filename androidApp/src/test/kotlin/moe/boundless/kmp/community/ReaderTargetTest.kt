package moe.boundless.kmp.community

import moe.boundless.core.model.community.Look
import moe.boundless.core.model.community.LookFrame
import moe.boundless.core.model.community.LookPattern
import moe.boundless.core.model.community.Person
import moe.boundless.core.model.community.TagStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReaderTargetTest {
    private val ren =
        Person(
            username = "ren",
            displayName = "Ren",
            accent = "#4B3AED",
            portrait = null,
            frame = Look(LookPattern.Dots, "#4B3AED", "#17AACB", LookFrame.Aurora, TagStyle.Plain),
        )

    @Test
    fun `a reader keeps their frame and colours through the route`() {
        val back = ReaderTarget.of(ReaderTarget.of(ren, friend = true).toDest())

        assertEquals("ren", back.username)
        assertEquals(true, back.friend)
        assertEquals(LookFrame.Aurora, back.look?.frame)
        assertEquals("#4B3AED", back.look?.c0)
        assertEquals("#17AACB", back.look?.c1)
    }

    @Test
    fun `a reader with no frame has no look to wear`() {
        val back = ReaderTarget.of(ReaderTarget.of(ren.copy(frame = null)).toDest())

        assertNull(back.look)
    }

    @Test
    fun `a name in the list carries what the card needs before anything is read`() {
        val dest = ReaderTarget("kei", "Kei", "https://img/kei.png", "#12A37E", friend = false, look = null).toDest()

        assertEquals("Kei", dest.name)
        assertEquals("https://img/kei.png", dest.portrait)
        assertEquals("#12A37E", dest.accent)
    }
}
