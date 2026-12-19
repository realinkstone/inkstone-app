package moe.boundless.core.model.series

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SeriesPageSettingsTest {
    @Test
    fun `the defaults are the Flutter ones`() {
        val settings = SeriesPageSettings()
        assertFalse(settings.bannerEnabled)
        assertEquals(SeriesBannerRange.Full, settings.bannerRange)
        assertEquals(SeriesBannerLook(blur = 35, transition = 100, topOpacity = 90), settings.bannerLook)
        assertTrue(settings.bannerScrollLinked)
        assertNull(settings.synopsisExpandedByDefault)
        assertEquals(SeriesDefaultPane.Info, settings.defaultPane)
    }

    @Test
    fun `the preset is derived from the three numbers`() {
        assertEquals(SeriesBannerPreset.Balanced, SeriesPageSettings().bannerPreset)
        assertEquals(SeriesBannerPreset.Clear, SeriesPageSettings().withPreset(SeriesBannerPreset.Clear).bannerPreset)
        assertEquals(SeriesBannerPreset.Soft, SeriesPageSettings().withPreset(SeriesBannerPreset.Soft).bannerPreset)
        val moved = SeriesPageSettings(bannerLook = SeriesBannerLook(blur = 36, transition = 100, topOpacity = 90))
        assertEquals(SeriesBannerPreset.Custom, moved.bannerPreset)
    }

    @Test
    fun `choosing Custom keeps the numbers`() {
        val moved = SeriesPageSettings(bannerLook = SeriesBannerLook(blur = 7, transition = 8, topOpacity = 9))
        assertEquals(moved, moved.withPreset(SeriesBannerPreset.Custom))
    }

    @Test
    fun `the named presets carry the Flutter numbers`() {
        assertEquals(SeriesBannerLook(12, 50, 95), SeriesBannerPreset.Clear.look)
        assertEquals(SeriesBannerLook(35, 100, 90), SeriesBannerPreset.Balanced.look)
        assertEquals(SeriesBannerLook(60, 100, 85), SeriesBannerPreset.Soft.look)
        assertNull(SeriesBannerPreset.Custom.look)
    }

    @Test
    fun `the banner is 1_2 wide tall in Full and 0_6 in Half`() {
        assertEquals(1.2, SeriesBannerRange.Full.heightFactor)
        assertEquals(0.6, SeriesBannerRange.Half.heightFactor)
    }

    @Test
    fun `the blur sigma is 0_24 a step and the mask follows the numbers`() {
        val look = SeriesBannerLook(blur = 50, transition = 40, topOpacity = 75)
        assertEquals(12.0, look.sigma, 1e-9)
        assertEquals(0.75f, look.topAlpha)
        assertEquals(0.4f, look.fadeEnd)
    }

    @Test
    fun `a banner is clamped to 0 to 100`() {
        assertEquals(SeriesBannerLook(0, 100, 0), SeriesBannerLook.clamped(-4, 250, -1))
    }

    @Test
    fun `a pinned banner fades out as the page scrolls past its height`() {
        assertEquals(1f, SeriesBannerLook.pinnedOpacity(0f, 400f))
        assertEquals(0.5f, SeriesBannerLook.pinnedOpacity(200f, 400f))
        assertEquals(0f, SeriesBannerLook.pinnedOpacity(900f, 400f))
        assertEquals(0f, SeriesBannerLook.pinnedOpacity(10f, 0f))
    }

    @Test
    fun `Full always moves with the page and Half can stay pinned`() {
        assertTrue(SeriesPageSettings(bannerRange = SeriesBannerRange.Full, bannerScrollLinked = false).bannerScrollsWithContent)
        assertFalse(SeriesPageSettings(bannerRange = SeriesBannerRange.Half, bannerScrollLinked = false).bannerScrollsWithContent)
        assertTrue(SeriesPageSettings(bannerRange = SeriesBannerRange.Half, bannerScrollLinked = true).bannerScrollsWithContent)
    }

    @Test
    fun `the page a series opens on follows the choice and the last one used`() {
        assertEquals(0, SeriesPageSettings(defaultPane = SeriesDefaultPane.Info, lastPane = 1).initialPane)
        assertEquals(1, SeriesPageSettings(defaultPane = SeriesDefaultPane.Read, lastPane = 0).initialPane)
        assertEquals(1, SeriesPageSettings(defaultPane = SeriesDefaultPane.Last, lastPane = 1).initialPane)
        assertEquals(0, SeriesPageSettings(defaultPane = SeriesDefaultPane.Last, lastPane = 0).initialPane)
    }

    @Test
    fun `a tap on an Info card opens it unless the reader turned that off`() {
        assertTrue(SeriesPageSettings().tapToExpandInfo)
        assertFalse(SeriesPageSettings(tapToExpandInfo = false).tapToExpandInfo)
    }

    @Test
    fun `Comments is not a page to reopen on`() {
        assertTrue(SeriesPageSettings.isReopenable(0))
        assertTrue(SeriesPageSettings.isReopenable(1))
        assertFalse(SeriesPageSettings.isReopenable(2))
        assertFalse(SeriesPageSettings.isReopenable(-1))
    }

    @Test
    fun `the synopsis follows the platform until the reader chooses`() {
        assertTrue(SeriesPageSettings().synopsisExpanded(platformDefault = true))
        assertFalse(SeriesPageSettings().synopsisExpanded(platformDefault = false))
        assertFalse(SeriesPageSettings(synopsisExpandedByDefault = false).synopsisExpanded(platformDefault = true))
        assertTrue(SeriesPageSettings(synopsisExpandedByDefault = true).synopsisExpanded(platformDefault = false))
    }

    @Test
    fun `stored names read back and an unknown one takes the default`() {
        assertEquals(SeriesBannerRange.Half, SeriesBannerRange.of("half", SeriesBannerRange.Full))
        assertEquals(SeriesBannerRange.Full, SeriesBannerRange.of("wide", SeriesBannerRange.Full))
        assertEquals(SeriesDefaultPane.Last, SeriesDefaultPane.of("last", SeriesDefaultPane.Info))
        assertEquals(SeriesDefaultPane.Info, SeriesDefaultPane.of(null, SeriesDefaultPane.Info))
    }
}
