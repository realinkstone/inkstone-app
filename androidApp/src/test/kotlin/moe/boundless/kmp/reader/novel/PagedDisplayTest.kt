package moe.boundless.kmp.reader.novel

import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.core.model.reader.novel.ProseSlice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertSame

class PagedDisplayTest {
    private val paragraphs = listOf("one", "two", "three")

    private fun slice(paragraph: Int) =
        ProseSlice(paragraph, 0, paragraphs[paragraph].length, 0.0, 10.0, startsParagraph = true, endsParagraph = true)

    private fun key(perScreen: Int = 1) = PageLayoutKey("c", paragraphs, NovelFont.System, 48f, 1f, false, 300, 700, 28, perScreen)

    private fun display(
        pages: Int,
        perScreen: Int,
        rtl: Boolean = false,
    ): PagedDisplay {
        val screen = ScreenPx(perScreen, 300, 96, 48, 100, rtl, null)
        val style = ProseStyle(TestFaces.typeface, LayoutSpec(48f, 1f, false), 0xFF000000.toInt(), false, 300, 28)
        return PagedDisplay(key(perScreen), style, screen, List(pages) { listOf(slice(it % 3)) }, ProseDocument(paragraphs))
    }

    @Test
    fun `one column to a screen makes a screen of every page`() {
        val d = display(pages = 5, perScreen = 1)
        assertEquals(5, d.screens)
        assertEquals(5, d.pageCount)
        assertEquals(3, d.firstColumn(3))
    }

    @Test
    fun `a spread makes a screen of two pages and the last one may hold a single page`() {
        assertEquals(3, display(pages = 5, perScreen = 2).screens)
        assertEquals(2, display(pages = 4, perScreen = 2).screens)
        assertEquals(4, display(pages = 5, perScreen = 2).firstColumn(2))
        assertEquals(2, display(pages = 5, perScreen = 2).firstColumn(1))
    }

    @Test
    fun `a chapter of no pages still has one screen and a screen past the end is held to the last page`() {
        assertEquals(1, display(pages = 0, perScreen = 1).screens)
        assertEquals(4, display(pages = 5, perScreen = 1).firstColumn(40))
        assertEquals(0, display(pages = 0, perScreen = 1).firstColumn(3))
    }

    @Test
    fun `the text and the bleed of a page are built once`() {
        val d = display(pages = 3, perScreen = 1)
        assertSame(d.text(1), d.text(1))
        assertSame(d.bleed(2), d.bleed(2))
        assertEquals("two", d.text(1).text)
    }

    @Test
    fun `a change of colours or direction keeps the pages and replaces the style or the screen`() {
        val d = display(pages = 3, perScreen = 2)
        val recolored = d.with(style = d.style.recolored(0xFFFFFFFF.toInt(), true))
        assertSame(d.pages, recolored.pages)
        assertEquals(true, recolored.style.darkPage)
        assertEquals(d.style.widthPx, recolored.style.widthPx)
        val mirrored = d.with(screen = d.screen.copy(rtl = true))
        assertEquals(true, mirrored.screen.rtl)
        assertSame(d.style, mirrored.style)
    }

    @Test
    fun `two keys are equal exactly when nothing that moves a line differs`() {
        assertEquals(key(), key())
        assertNotEquals(key(), key().copy(columnWidthPx = 301))
        assertNotEquals(key(), key().copy(justify = true))
        assertNotEquals(key(), key().copy(perScreen = 2))
        assertNotEquals(key(), key().copy(paragraphs = paragraphs + "four"))
        assertEquals(key(), key().copy(paragraphs = paragraphs.toList()))
    }
}
