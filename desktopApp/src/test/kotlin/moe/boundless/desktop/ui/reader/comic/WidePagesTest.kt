package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.ZoomStartPosition
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WidePagesTest {
    private val rotatePaged = ComicReaderSettings(pagedRotateWidePages = true)
    private val zoomPaged = ComicReaderSettings(pagedAutoZoomWidePages = true)

    @Test
    fun `the first page is never treated`() {
        assertEquals(WideTreatment.None, WidePages.treatment(rotatePaged, strip = false, page = 0, aspect = 1.6, portrait = true))
    }

    @Test
    fun `a page is wide only above 1 15`() {
        assertEquals(WideTreatment.None, WidePages.treatment(rotatePaged, false, 3, 1.15, true))
        assertEquals(WideTreatment.Rotate, WidePages.treatment(rotatePaged, false, 3, 1.16, true))
    }

    @Test
    fun `an unmeasured page is not wide`() {
        assertEquals(WideTreatment.None, WidePages.treatment(rotatePaged, false, 3, null, true))
    }

    @Test
    fun `rotate needs a window taller than it is wide`() {
        assertEquals(WideTreatment.None, WidePages.treatment(rotatePaged, false, 3, 1.6, portrait = false))
        assertEquals(WideTreatment.Rotate, WidePages.treatment(rotatePaged, false, 3, 1.6, portrait = true))
    }

    @Test
    fun `rotate wins over auto zoom`() {
        val both = ComicReaderSettings(pagedRotateWidePages = true, pagedAutoZoomWidePages = true)
        assertEquals(WideTreatment.Rotate, WidePages.treatment(both, false, 3, 1.6, portrait = true))
        assertEquals(WideTreatment.AutoZoom, WidePages.treatment(both, false, 3, 1.6, portrait = false))
    }

    @Test
    fun `the paged and strip switches are separate`() {
        assertEquals(WideTreatment.None, WidePages.treatment(zoomPaged, strip = true, page = 3, aspect = 1.6, portrait = true))
        val strip = ComicReaderSettings(longStripAutoZoomWidePages = true)
        assertEquals(WideTreatment.AutoZoom, WidePages.treatment(strip, strip = true, page = 3, aspect = 1.6, portrait = true))
        assertEquals(WideTreatment.None, WidePages.treatment(strip, strip = false, page = 3, aspect = 1.6, portrait = true))
    }

    @Test
    fun `auto zoom anchors on the leading edge of the reading direction`() {
        val ltr = WidePages.autoZoom(zoomPaged.copy(readingMode = ComicReadingMode.PagedLtr), 1.6, 400.0, 800.0)
        assertEquals(1.6, ltr.scale)
        assertTrue(abs(ltr.translateX) < 1e-9)
        val rtl = WidePages.autoZoom(zoomPaged.copy(readingMode = ComicReadingMode.PagedRtl), 1.6, 400.0, 800.0)
        assertTrue(abs(rtl.translateX - -400.0 * 0.6) < 1e-9)
    }

    @Test
    fun `the zoom target is held between 1 4 and 2 2`() {
        assertEquals(1.4, WidePages.autoZoom(zoomPaged, 1.2, 400.0, 800.0).scale)
        assertEquals(2.2, WidePages.autoZoom(zoomPaged, 3.0, 400.0, 800.0).scale)
    }

    @Test
    fun `a chosen start position beats the reading direction`() {
        val left = zoomPaged.copy(readingMode = ComicReadingMode.PagedRtl, zoomStartPosition = ZoomStartPosition.Left)
        assertTrue(abs(WidePages.autoZoom(left, 1.6, 400.0, 800.0).translateX) < 1e-9)
    }

    @Test
    fun `only pan wide images lets a finger move the zoomed page`() {
        assertTrue(WidePages.panLocked(ComicReaderSettings(), strip = false))
        assertFalse(WidePages.panLocked(ComicReaderSettings(pagedPanWideImages = true), strip = false))
        assertFalse(WidePages.panLocked(ComicReaderSettings(longStripPanWideImages = true), strip = true))
        assertTrue(WidePages.panLocked(ComicReaderSettings(pagedPanWideImages = true), strip = true))
    }
}
