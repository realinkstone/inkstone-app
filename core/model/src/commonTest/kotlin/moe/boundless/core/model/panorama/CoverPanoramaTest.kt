package moe.boundless.core.model.panorama

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class CoverPanoramaTest {
    @Test
    fun `the defaults are off smooth moving normal`() {
        val settings = CoverPanoramaSettings()
        assertFalse(settings.enabled)
        assertEquals(PanoramaLook.Smooth, settings.look)
        assertTrue(settings.motion)
        assertEquals(PanoramaSpeed.Normal, settings.speed)
    }

    @Test
    fun `the looks carry the Flutter numbers`() {
        assertEquals(0.010, PanoramaLook.Crisp.sigmaFraction)
        assertEquals(0.46, PanoramaLook.Crisp.glassFadeStart)
        assertEquals(0.019, PanoramaLook.Smooth.sigmaFraction)
        assertEquals(0.16, PanoramaLook.Smooth.glassVeil)
        assertEquals(0.034, PanoramaLook.Hazy.sigmaFraction)
        assertEquals(0.36, PanoramaLook.Hazy.flatCap)
    }

    @Test
    fun `the speeds divide every period by 0_6 1 and 1_6`() {
        assertEquals(listOf(0.6, 1.0, 1.6), PanoramaSpeed.entries.map { it.rate })
    }

    @Test
    fun `stored names read back and an unknown one takes the default`() {
        assertEquals(PanoramaLook.Hazy, PanoramaLook.of("hazy", PanoramaLook.Smooth))
        assertEquals(PanoramaLook.Smooth, PanoramaLook.of("misty", PanoramaLook.Smooth))
        assertEquals(PanoramaSpeed.Fast, PanoramaSpeed.of("fast", PanoramaSpeed.Normal))
        assertEquals(PanoramaSpeed.Normal, PanoramaSpeed.of(null, PanoramaSpeed.Normal))
    }

    @Test
    fun `the seed is the 32 bit FNV-1a of the text`() {
        assertEquals(0x811c9dc5.toInt(), CoverPanorama.seedHash(""))
        assertEquals(0xe40c292c.toInt(), CoverPanorama.seedHash("a"))
        assertEquals(CoverPanorama.seedHash("src:m1"), CoverPanorama.seedHash("src:m1"))
        assertNotEquals(CoverPanorama.seedHash("src:m1"), CoverPanorama.seedHash("src:m2"))
    }

    @Test
    fun `the blur sigma is a fraction of the width and never under 1_5`() {
        assertEquals(1.5, CoverPanorama.sigmaPx(PanoramaLook.Crisp, 100.0))
        assertEquals(0.019 * 480, CoverPanorama.sigmaPx(PanoramaLook.Smooth, 480.0), 1e-9)
        assertEquals(14, CoverPanorama.bakePad(4.6))
    }

    @Test
    fun `the decode edge follows the width of the mount`() {
        assertEquals(320, CoverPanorama.decodeEdgePx(499.0))
        assertEquals(480, CoverPanorama.decodeEdgePx(500.0))
        assertEquals(480, CoverPanorama.decodeEdgePx(799.0))
        assertEquals(640, CoverPanorama.decodeEdgePx(800.0))
    }

    @Test
    fun `the motion is a pure function of time and stays inside the bounds`() {
        for (t in listOf(0.0, 7.5, 27.0, 54.0, 300.0)) {
            val pose = CoverPanorama.pose(t, 1.0, 12345)
            assertTrue(pose.scale in 1.06..1.15, "scale ${pose.scale}")
            assertTrue(pose.panX in -1.0..1.0)
            assertTrue(pose.panY in -1.0..1.0)
        }
        assertEquals(CoverPanorama.pose(10.0, 1.0, 9), CoverPanorama.pose(10.0, 1.0, 9))
        assertEquals(1.06, CoverPanorama.pose(0.0, 1.0, 9).scale, 1e-9)
        assertEquals(1.15, CoverPanorama.pose(27.0, 1.0, 9).scale, 1e-9)
    }

    @Test
    fun `a faster speed reaches the same pose sooner`() {
        assertEquals(CoverPanorama.pose(27.0, 1.0, 5).scale, CoverPanorama.pose(27.0 / 1.6, 1.6, 5).scale, 1e-9)
    }

    @Test
    fun `the window stays inside the picture whatever the pose`() {
        for (t in listOf(0.0, 13.0, 27.0, 40.0)) {
            val w = CoverPanorama.srcWindow(600.0, 900.0, 2.0, CoverPanorama.pose(t, 1.0, 77))
            assertTrue(w.left >= 0 && w.top >= 0)
            assertTrue(w.left + w.width <= 600.0 + 1e-6)
            assertTrue(w.top + w.height <= 900.0 + 1e-6)
        }
    }

    @Test
    fun `the window takes the aspect of the box and holds a still picture whole`() {
        val still = CoverPanorama.srcWindow(600.0, 900.0, 1.0, CoverPanorama.STILL)
        assertEquals(600.0, still.width, 1e-9)
        assertEquals(600.0, still.height, 1e-9)
        assertEquals(0.0, still.left, 1e-9)
        // The window sits toward the top of the picture, where the faces are: 0.35 of the slack.
        assertEquals(0.35 * 300.0, still.top, 1e-9)
    }

    @Test
    fun `the glass fade is whole until it starts and nothing at the foot`() {
        assertEquals(1.0, CoverPanorama.glassAlphaAt(PanoramaLook.Smooth, 0.34))
        assertEquals(0.0, CoverPanorama.glassAlphaAt(PanoramaLook.Smooth, 1.0), 1e-12)
        assertTrue(CoverPanorama.glassAlphaAt(PanoramaLook.Smooth, 0.6) in 0.0..1.0)
        assertEquals(0.5, CoverPanorama.glassAlphaAt(PanoramaLook.Smooth, 0.34 + 0.66 / 2), 1e-9)
    }

    @Test
    fun `the glass has twelve rows from the top to the bottom`() {
        val rows = CoverPanorama.glassRowFractions(PanoramaLook.Crisp)
        assertEquals(12, rows.size)
        assertEquals(0.0, rows.first())
        assertEquals(1.0, rows.last())
        assertEquals(rows.sorted(), rows)
        assertEquals(1.0, CoverPanorama.glassRowAlphas(PanoramaLook.Crisp).first())
    }

    @Test
    fun `the flat composite is full at the top half at 0_6 and none at the bottom`() {
        assertEquals(1.0, CoverPanorama.flatShape(0.0))
        assertEquals(0.5, CoverPanorama.flatShape(0.6), 1e-12)
        assertEquals(0.0, CoverPanorama.flatShape(1.0), 1e-12)
        assertEquals(0.41, CoverPanorama.flatWeight(PanoramaLook.Smooth, 0.0), 1e-12)
    }

    @Test
    fun `the banner heights`() {
        assertEquals(480.0, CoverPanorama.glassBannerHeight(800.0), 1e-9)
        assertEquals(620.0, CoverPanorama.glassBannerHeight(2000.0))
        assertEquals(284.0, CoverPanorama.flatBannerHeight(44.0))
    }

    @Test
    fun `scrolling fades the cover out over 0_7 of its height`() {
        assertEquals(1.0, CoverPanorama.scrollAlpha(0.0, 400.0))
        assertEquals(0.0, CoverPanorama.scrollAlpha(280.0, 400.0), 1e-12)
        assertEquals(0.5, CoverPanorama.scrollAlpha(140.0, 400.0), 1e-9)
        assertEquals(0.0, CoverPanorama.scrollAlpha(10.0, 0.0))
    }

    @Test
    fun `the fade in takes 0_6 seconds`() {
        assertEquals(0.0, CoverPanorama.fadeIn(0.0))
        assertEquals(0.5, CoverPanorama.fadeIn(0.3), 1e-9)
        assertEquals(1.0, CoverPanorama.fadeIn(5.0))
    }

    @Test
    fun `the motion freezes below 0_01 and resumes above 0_04`() {
        assertTrue(CoverPanorama.visible(0.02, wasVisible = true))
        assertFalse(CoverPanorama.visible(0.005, wasVisible = true))
        assertFalse(CoverPanorama.visible(0.03, wasVisible = false))
        assertTrue(CoverPanorama.visible(0.05, wasVisible = false))
    }
}
