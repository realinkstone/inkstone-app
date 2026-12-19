package moe.boundless.ui.app.community

import androidx.compose.ui.graphics.Color
import moe.boundless.core.model.community.FrameSpec
import moe.boundless.core.model.community.LookFrame
import moe.boundless.core.model.community.Medal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CommunityPartsTest {
    private fun paint(
        frame: LookFrame,
        reduceMotion: Boolean = false,
    ) = FramePaint.of(FrameSpec.of(frame, "#4B3AED", "#17AACB"), reduceMotion)

    @Test
    fun `a six digit hex word is a colour`() {
        assertEquals(Color(0xFF4B3AED), CommunityPalette.hex("#4B3AED"))
        assertEquals(Color(0xFF17AACB), CommunityPalette.hex("#17aacb"))
    }

    @Test
    fun `a word that is not a hex colour gives the fallback`() {
        assertEquals(Color.Red, CommunityPalette.hex("4B3AED", Color.Red))
        assertEquals(Color.Red, CommunityPalette.hex("#4B3AE", Color.Red))
        assertEquals(Color.Red, CommunityPalette.hex("#GGGGGG", Color.Red))
        assertEquals(Color.Red, CommunityPalette.hex(null, Color.Red))
    }

    @Test
    fun `each medal has its own metal and the numerals follow the first three places`() {
        assertEquals(Medal.Gold, medalOfPlace(1))
        assertEquals(Medal.Silver, medalOfPlace(2))
        assertEquals(Medal.Bronze, medalOfPlace(3))
        assertNull(medalOfPlace(4))
        assertNull(medalOfPlace(0))
        assertEquals(CommunityPalette.Gold, CommunityPalette.metal(Medal.Gold))
    }

    @Test
    fun `no spec and the plain frame draw nothing`() {
        assertFalse(FramePaint.of(null, reduceMotion = false).visible)
        assertFalse(paint(LookFrame.Plain).visible)
    }

    @Test
    fun `the edge frame is one flat ring and the duo frame has a second thin line`() {
        val edge = paint(LookFrame.Edge)
        assertTrue(edge.visible)
        assertEquals(1, edge.colors.size)
        assertEquals(0f, edge.innerDp)
        val duo = paint(LookFrame.Duo)
        assertEquals(2, duo.colors.size)
        assertEquals(1f, duo.innerDp)
    }

    @Test
    fun `sheen is the one frame that loops and stands still with reduced motion`() {
        assertEquals(listOf(LookFrame.Sheen), LookFrame.entries.filter { paint(it).loops })
        val still = paint(LookFrame.Sheen, reduceMotion = true)
        assertFalse(still.loops)
        assertTrue(still.visible)
    }

    @Test
    fun `aurora gets its wash and the others do not`() {
        assertEquals(listOf(LookFrame.Aurora), LookFrame.entries.filter { paint(it).wash })
    }

    @Test
    fun `a metal reads its three stops from the tokens and never loops`() {
        listOf(
            LookFrame.Gold to CommunityPalette.Gold,
            LookFrame.Silver to CommunityPalette.Silver,
            LookFrame.Bronze to CommunityPalette.Bronze,
        ).forEach { (frame, stops) ->
            val metal = paint(frame)
            assertEquals(stops, metal.colors)
            assertFalse(metal.loops)
            assertEquals(1f, metal.innerDp)
        }
        assertNotEquals(paint(LookFrame.Gold).colors, paint(LookFrame.Silver).colors)
    }

    @Test
    fun `a colour that does not parse falls back instead of crashing`() {
        assertTrue(FramePaint.of(FrameSpec.of(LookFrame.Edge, "nonsense", "#17AACB"), reduceMotion = false).visible)
    }

    @Test
    fun `days left count whole days and never go below zero`() {
        val day = 24L * 60 * 60 * 1000
        assertEquals(6, daysLeft(6 * day + 1000, 0))
        assertEquals(0, daysLeft(1000, 0))
        assertEquals(0, daysLeft(0, day))
        assertNull(daysLeft(null, 0))
    }

    @Test
    fun `the season bar fills between its two dates and is hidden without them`() {
        assertEquals(0.5f, seasonProgress(0, 100, 50))
        assertEquals(0f, seasonProgress(10, 100, 0))
        assertEquals(1f, seasonProgress(0, 100, 500))
        assertNull(seasonProgress(null, 100, 50))
        assertNull(seasonProgress(100, 100, 50))
    }

    @Test
    fun `a share of points shows a decimal only when it is small`() {
        assertEquals("9.1%", shareText(0.091))
        assertEquals("25%", shareText(0.25))
    }
}
