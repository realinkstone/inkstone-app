package moe.boundless.kmp.reader.novel

import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.feature.reader.rules.NovelBreakGeometry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The cases of `proseVerticalInsets` in `prose_layout_test`, and the column arithmetic of `_buildBody`. */
class NovelMetricsTest {
    private fun insets(
        margins: Double,
        fullScreen: Boolean,
        cutout: Double,
    ) = NovelMetrics.verticalInsets(margins, fullScreen, cutout)

    @Test
    fun `100 percent is the original 64 and 88 point padding`() {
        for (fullScreen in listOf(true, false)) {
            val v = insets(100.0, fullScreen, 59.0)
            assertEquals(64.0, v.top)
            assertEquals(88.0, v.bottom)
        }
    }

    @Test
    fun `both insets scale above 100 percent`() {
        val v = insets(150.0, true, 59.0)
        assertEquals(96.0, v.top)
        assertEquals(132.0, v.bottom)
    }

    @Test
    fun `both insets scale below 100 percent without full screen`() {
        val v = insets(50.0, false, 59.0)
        assertEquals(32.0, v.top)
        assertEquals(44.0, v.bottom)
    }

    @Test
    fun `50 percent never puts the first line under a 59 point cutout`() {
        val v = insets(50.0, true, 59.0)
        assertTrue(v.top > 59.0)
        assertEquals(44.0, v.bottom)
    }

    @Test
    fun `a small status bar still lets the top shrink`() {
        assertEquals(32.0, insets(50.0, true, 24.0).top)
    }

    @Test
    fun `the top never shrinks as the slider rises under a cutout`() {
        var previous = 0.0
        var margins = 50.0
        while (margins <= 150.0) {
            val top = insets(margins, true, 59.0).top
            assertTrue(top >= previous, "$margins percent")
            previous = top
            margins += 5.0
        }
    }

    @Test
    fun `the text is 16 points on a phone and 18 on a large window times the size and the face`() {
        val settings = NovelReaderSettings(fontSize = 110.0, font = NovelFont.LiterarySerif)
        assertEquals(16.0 * 1.1 * 1.16, NovelMetrics.textSizeSp(settings, largeWindow = false), 1e-9)
        assertEquals(18.0 * 1.1 * 1.16, NovelMetrics.textSizeSp(settings, largeWindow = true), 1e-9)
        assertEquals(16.0, NovelMetrics.textSizeSp(NovelReaderSettings(), largeWindow = false), 1e-9)
    }

    @Test
    fun `the side margin scales with the margins setting`() {
        assertEquals(24.0, NovelMetrics.sideMargin(NovelReaderSettings()))
        assertEquals(12.0, NovelMetrics.sideMargin(NovelReaderSettings(margins = 50.0)))
    }

    @Test
    fun `a large window caps the line at 700 scaled the other way and a phone has no cap`() {
        assertEquals(700.0, NovelMetrics.measure(NovelReaderSettings(), largeWindow = true))
        assertEquals(1400.0, NovelMetrics.measure(NovelReaderSettings(margins = 50.0), largeWindow = true))
        assertEquals(Double.POSITIVE_INFINITY, NovelMetrics.measure(NovelReaderSettings(), largeWindow = false))
    }

    @Test
    fun `a spread needs a large window in landscape and 900 points`() {
        assertTrue(NovelMetrics.spreadFits(1194.0, 834.0, largeWindow = true))
        assertTrue(NovelMetrics.spreadFits(900.0, 800.0, largeWindow = true))
        assertFalse(NovelMetrics.spreadFits(899.0, 600.0, largeWindow = true))
        assertFalse(NovelMetrics.spreadFits(834.0, 1194.0, largeWindow = true))
        assertFalse(NovelMetrics.spreadFits(1194.0, 834.0, largeWindow = false))
    }

    @Test
    fun `a phone page is one column inside the side margins`() {
        val g = NovelMetrics.paged(widthDp = 400.0, heightDp = 800.0, settings = NovelReaderSettings(), largeWindow = false)
        assertEquals(1, g.perScreen)
        assertFalse(g.spread)
        assertEquals(352.0, g.columnWidth)
        assertEquals(24.0, g.side)
        assertEquals(800.0 - 64.0 - 88.0, g.textHeight)
    }

    @Test
    fun `a wide window shows two columns with a gutter twice the outer margin`() {
        val g = NovelMetrics.paged(widthDp = 1194.0, heightDp = 834.0, settings = NovelReaderSettings(), largeWindow = true)
        assertEquals(2, g.perScreen)
        assertTrue(g.spread)
        assertEquals(96.0, g.gutter)
        // (1194 - 96 - 96) / 2 = 501, under the 700 point line.
        assertEquals(501.0, g.columnWidth)
        assertEquals(48.0, g.side)
    }

    @Test
    fun `turning the spread off keeps one column and the window stays the judge of fit`() {
        val off = NovelMetrics.paged(1194.0, 834.0, NovelReaderSettings(dualPage = false), largeWindow = true)
        assertEquals(1, off.perScreen)
        val portrait = NovelMetrics.paged(834.0, 1194.0, NovelReaderSettings(), largeWindow = true)
        assertEquals(1, portrait.perScreen)
    }

    @Test
    fun `a column never narrows past one point and a long line is capped`() {
        val narrow = NovelMetrics.paged(10.0, 800.0, NovelReaderSettings(margins = 150.0), largeWindow = false)
        assertEquals(1.0, narrow.columnWidth)
        val wide = NovelMetrics.paged(800.0, 1200.0, NovelReaderSettings(), largeWindow = true)
        assertEquals(700.0, wide.columnWidth)
        assertEquals(50.0, wide.side)
    }

    @Test
    fun `the scrolling column fills a phone and is centred at the cap on a tablet`() {
        val phone = NovelMetrics.scrolled(400.0, NovelReaderSettings(), largeWindow = false)
        assertEquals(24.0, phone.side)
        assertEquals(352.0, phone.textWidth)
        val tablet = NovelMetrics.scrolled(1000.0, NovelReaderSettings(), largeWindow = true)
        assertEquals(150.0, tablet.side)
        assertEquals(700.0, tablet.textWidth)
    }

    @Test
    fun `the scrolling text keeps the room for the break card under its last line`() {
        val phone = NovelMetrics.scrolled(400.0, NovelReaderSettings(), largeWindow = false)
        assertEquals(88.0 + NovelBreakGeometry.ROOM, phone.insets.bottom)
        assertEquals(64.0, phone.insets.top)
        val tight = NovelMetrics.scrolled(400.0, NovelReaderSettings(marginsVertical = 50.0), largeWindow = false)
        assertEquals(NovelBreakGeometry.MIN_MARGIN + NovelBreakGeometry.ROOM, tight.insets.bottom)
    }

    @Test
    fun `a paged screen keeps its own insets without the room`() {
        val page = NovelMetrics.paged(400.0, 800.0, NovelReaderSettings(), largeWindow = false)
        assertEquals(88.0, page.insets.bottom)
    }
}
