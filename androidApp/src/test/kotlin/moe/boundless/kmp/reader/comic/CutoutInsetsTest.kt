package moe.boundless.kmp.reader.comic

import kotlin.test.Test
import kotlin.test.assertEquals

/** Show Content in Cutout: the pages leave room for the cutout unless the window plan (tested in feature/reader) lets them draw into it. */
class CutoutInsetsTest {
    private val notch = CutoutInsets(left = 0, top = 96, right = 0, bottom = 0)
    private val hole = CutoutInsets(left = 110, top = 0, right = 0, bottom = 0)

    @Test
    fun `pages that may draw into the cutout leave no room`() {
        assertEquals(CutoutInsets.None, CutoutInsets.keeping(intoCutout = true, raw = notch))
        assertEquals(CutoutInsets.None, CutoutInsets.keeping(intoCutout = true, raw = hole))
    }

    @Test
    fun `pages that may not draw into the cutout keep clear of all of it`() {
        assertEquals(notch, CutoutInsets.keeping(intoCutout = false, raw = notch))
        assertEquals(hole, CutoutInsets.keeping(intoCutout = false, raw = hole))
    }

    @Test
    fun `a window with no cutout asks for nothing either way`() {
        assertEquals(CutoutInsets.None, CutoutInsets.keeping(intoCutout = false, raw = CutoutInsets.None))
    }
}
