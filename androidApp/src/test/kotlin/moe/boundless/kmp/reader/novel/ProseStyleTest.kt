package moe.boundless.kmp.reader.novel

import moe.boundless.core.model.reader.novel.ProseSlice
import kotlin.test.Test
import kotlin.test.assertEquals

class ProseStyleTest {
    private fun slice(
        clipTop: Double,
        clipBottom: Double,
    ) = ProseSlice(0, 0, 10, 0.0, 20.0, startsParagraph = true, endsParagraph = true, clipTop = clipTop, clipBottom = clipBottom)

    @Test
    fun `the bleed of a page is the widest window its slices ask for`() {
        val bleed = Bleed.of(listOf(slice(-2.0, 1.0), slice(-5.0, 0.5), slice(3.0, 4.0)))

        assertEquals(5.0, bleed.top)
        assertEquals(4.0, bleed.bottom)
        assertEquals(Bleed.SIDE_DP, bleed.horizontal)
    }

    @Test
    fun `a window that starts inside the slice asks for no top bleed`() {
        val bleed = Bleed.of(listOf(slice(3.0, 0.0)))

        assertEquals(0.0, bleed.top)
        assertEquals(0.0, bleed.bottom)
    }

    @Test
    fun `an empty page bleeds only to the sides`() {
        assertEquals(PageBleed(Bleed.SIDE_DP, 0.0, 0.0), Bleed.of(emptyList()))
    }

    @Test
    fun `the bleed of a face is how far its bounds pass the box its lines are built from`() {
        val bleed = Bleed.ofFont(ascent = -40f, top = -46f, descent = 10f, bottom = 15f, density = 2f)

        assertEquals(3.0, bleed.top)
        assertEquals(2.5, bleed.bottom)
        val none = Bleed.ofFont(ascent = -40f, top = -38f, descent = 10f, bottom = 9f, density = 2f)
        assertEquals(0.0, none.top)
        assertEquals(0.0, none.bottom)
    }

    @Test
    fun `a bleed in pixels rounds up so a view is never narrower than it`() {
        assertEquals(7, Bleed.px(2.5, 2.75f))
        assertEquals(0, Bleed.px(0.0, 2.75f))
        assertEquals(9, Bleed.px(3.0, 3f))
    }
}
