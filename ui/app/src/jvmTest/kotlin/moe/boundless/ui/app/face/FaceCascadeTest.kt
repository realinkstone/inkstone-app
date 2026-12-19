package moe.boundless.ui.app.face

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FaceCascadeTest {
    private val files = "src/commonMain/composeResources/files/"
    private val cascade = FaceCascade.parse(File(files + "animeface.txt").readText())
    private val net = YuNet.parse(File(files + "yunet.txt").readText(), File(files + "yunet.bin").readBytes())

    private fun flat(
        w: Int,
        h: Int,
        v: Int,
    ) = ColorImage(w, h, IntArray(w * h) { v }, IntArray(w * h) { v }, IntArray(w * h) { v })

    @Test
    fun `a blank picture has no face`() {
        assertNull(FaceFocus.locate(cascade, net, flat(120, 180, 128)))
    }

    @Test
    fun `equalising spreads two greys over the whole range`() {
        val spread = GreyImage(2, 2, intArrayOf(10, 10, 20, 20)).equalised()
        assertEquals(listOf(0, 0, 255, 255), spread.pixels.toList())
    }

    @Test
    fun `equalising a flat picture stays flat`() {
        val flat = GreyImage(2, 2, IntArray(4) { 90 }).equalised()
        assertEquals(listOf(0, 0, 0, 0), flat.pixels.toList())
    }

    @Test
    fun `no faces gives no subject`() {
        assertNull(FaceFocus.subjectOf(emptyList(), 100, 200))
    }

    @Test
    fun `one face is the subject by itself`() {
        val s = FaceFocus.subjectOf(listOf(Hit(40f, 60f, 20f, 20f, 0.9f)), 100, 200)!!
        assertEquals(1, s.faces)
        assertEquals(0.5f, s.at.x)
        assertEquals(70f / 200f, s.at.y)
        assertEquals(20f / 200f, s.spread)
    }

    @Test
    fun `a second strong face is framed with the first and a low one is left out`() {
        val hits = listOf(Hit(10f, 20f, 30f, 30f, 0.9f), Hit(60f, 40f, 28f, 28f, 0.8f), Hit(80f, 150f, 24f, 24f, 0.9f))
        val s = FaceFocus.subjectOf(hits, 100, 200)!!
        assertEquals(2, s.faces)
        assertEquals((10f + 88f) / 2f / 100f, s.at.x)
        assertEquals((20f + 68f) / 2f / 200f, s.at.y)
    }

    @Test
    fun `a hit low on the cover is not a face`() {
        assertNull(FaceFocus.subjectOf(listOf(Hit(40f, 150f, 20f, 20f, 0.9f)), 100, 200))
    }

    @Test
    fun `a hit that is not sure enough is not a face`() {
        assertNull(FaceFocus.subjectOf(listOf(Hit(40f, 60f, 20f, 20f, 0.3f)), 100, 200))
    }

    @Test
    fun `a low false hit does not drag the frame off a real face`() {
        val s = FaceFocus.subjectOf(listOf(Hit(160f, 101f, 40f, 40f, 0.8f), Hit(304f, 431f, 55f, 55f, 0.8f)), 360, 540)!!
        assertEquals(1, s.faces)
        assertEquals(40f / 540f, s.spread)
    }

    @Test
    fun `scaling down takes the mean`() {
        val half = GreyImage(2, 2, intArrayOf(0, 100, 200, 100)).scaled(1, 1)
        assertEquals(100, half.pixels.single())
    }

    @Test
    fun `a big weak box does not outrank a small sure face`() {
        val torso = Hit(100f, 150f, 200f, 200f, 0.45f)
        val face = Hit(40f, 60f, 100f, 100f, 1.0f)
        val s = FaceFocus.subjectOf(listOf(torso, face), 360, 540)!!
        assertEquals(1, s.faces)
        assertEquals(100f / 540f, s.spread)
    }

    @Test
    fun `a speck of a box is not a face`() {
        assertNull(FaceFocus.subjectOf(listOf(Hit(40f, 60f, 20f, 20f, 0.9f)), 360, 540))
    }
}
