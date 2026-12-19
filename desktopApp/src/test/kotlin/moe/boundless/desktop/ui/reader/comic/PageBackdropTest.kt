package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ImageBackground
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val THEME_BACKGROUND = 0xFF123456.toInt()
private const val THEME_FOREGROUND = 0xFFEEEEEE.toInt()
private const val WHITE_EDGE = 0xFFFFFFFF.toInt()
private const val SEPIA_EDGE = 0xFFF1E4C3.toInt()

/** The cases of `comic_page_rendering_test` for the background. */
class PageBackdropTest {
    private fun root(
        background: ImageBackground,
        strip: Boolean = false,
        sampled: Int? = null,
    ) = PageBackdrop.root(ComicReaderSettings(imageBackground = background), strip, sampled, THEME_BACKGROUND, THEME_FOREGROUND)

    @Test
    fun `a fixed background keeps its colour`() {
        for (bg in listOf(ImageBackground.Black, ImageBackground.Dim, ImageBackground.White)) {
            assertEquals(bg.background, root(bg).background, "$bg")
            assertEquals(bg.foreground, root(bg).foreground, "$bg")
        }
    }

    @Test
    fun `follow theme tracks the theme`() {
        val colors = root(ImageBackground.Theme)
        assertEquals(THEME_BACKGROUND, colors.background)
        assertEquals(THEME_FOREGROUND, colors.foreground)
    }

    @Test
    fun `automatic starts dim and settles on the white page edge`() {
        assertEquals(ImageBackground.Auto.background, root(ImageBackground.Auto).background)
        val settled = root(ImageBackground.Auto, sampled = WHITE_EDGE)
        assertEquals(WHITE_EDGE, settled.background)
        assertEquals(0xFF111111.toInt(), settled.foreground)
    }

    @Test
    fun `automatic settles on a sepia edge`() {
        assertEquals(SEPIA_EDGE, root(ImageBackground.Auto, sampled = SEPIA_EDGE).background)
    }

    @Test
    fun `automatic on a strip keeps the fallback behind the list`() {
        assertEquals(ImageBackground.Auto.background, root(ImageBackground.Auto, strip = true, sampled = WHITE_EDGE).background)
    }

    @Test
    fun `each strip page paints its own edge colour under automatic`() {
        val auto = ComicReaderSettings(imageBackground = ImageBackground.Auto)
        assertEquals(SEPIA_EDGE, PageBackdrop.stripPage(auto, SEPIA_EDGE))
        assertEquals(ImageBackground.Auto.background, PageBackdrop.stripPage(auto, null))
    }

    @Test
    fun `no other background paints under a strip page`() {
        for (bg in ImageBackground.entries.filter { it != ImageBackground.Auto }) {
            assertNull(PageBackdrop.stripPage(ComicReaderSettings(imageBackground = bg), SEPIA_EDGE), "$bg")
        }
    }
}
