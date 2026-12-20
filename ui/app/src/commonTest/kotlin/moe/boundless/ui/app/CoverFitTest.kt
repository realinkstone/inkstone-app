package moe.boundless.ui.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CoverFitTest {
    @Test
    fun `a small poster on a wide hero sits to one side`() {
        assertTrue(CoverFit.aside(IntSize(300, 422), boxW = 3400f, boxH = 900f, density = 2f))
    }

    @Test
    fun `a full size cover fills`() {
        assertFalse(CoverFit.aside(IntSize(2000, 3000), boxW = 3400f, boxH = 900f, density = 2f))
    }

    @Test
    fun `a small poster on a phone fills`() {
        assertFalse(CoverFit.aside(IntSize(300, 422), boxW = 1179f, boxH = 1600f, density = 3f))
    }

    @Test
    fun `a small poster behind a phone series header fills`() {
        assertFalse(CoverFit.aside(IntSize(300, 422), boxW = 1320f, boxH = 1100f, density = 3f))
    }

    @Test
    fun `an unknown size fills`() {
        assertFalse(CoverFit.aside(IntSize.Zero, boxW = 3400f, boxH = 900f, density = 2f))
    }

    @Test
    fun `a face low on the cover is brought into the crop`() {
        val (size, at) = CoverFit.fill(IntSize(1000, 2000), boxW = 1000f, boxH = 500f, focus = Offset(0.5f, 0.6f))
        assertEquals(IntSize(1000, 2000), size)
        assertEquals(IntOffset(0, -990), at)
    }

    @Test
    fun `a face is put in the clear band and not at the fixed height`() {
        val clear = 0.1f..0.5f
        val at = CoverFit.faceAt(boxH = 400f, clear = clear)
        assertEquals(400f * (0.1f + 0.4f * CoverFit.FACE_IN_BAND), at)
        assertTrue(at > 400f * 0.1f && at < 400f * 0.5f)
    }

    @Test
    fun `the whole box clear keeps the usual face height`() {
        assertEquals(400f * CoverFit.FACE_AT, CoverFit.faceAt(boxH = 400f, clear = 0f..1f))
    }

    @Test
    fun `a banded crop lifts the face above the words`() {
        val (_, plain) = CoverFit.fill(IntSize(1000, 2000), 1000f, 500f, Offset(0.5f, 0.6f))
        val (_, banded) = CoverFit.fill(IntSize(1000, 2000), 1000f, 500f, Offset(0.5f, 0.6f), clear = 0.1f..0.5f)
        assertTrue(banded.y < plain.y, "banded ${banded.y} against plain ${plain.y}")
    }

    @Test
    fun `a group taller than the clear band keeps its top in the band`() {
        // Faces spread over 40 percent of a 2000 high picture shown at 1000 wide: 800 px against a 200 px band.
        val (_, at) = CoverFit.fill(IntSize(1000, 2000), 1000f, 500f, Offset(0.5f, 0.5f), clear = 0.1f..0.5f, spread = 0.4f)
        // The group top is at 0.5 * 2000 - 400 = 600 in the picture and goes to the band top, 50.
        assertEquals(50 - 600, at.y)
    }

    @Test
    fun `the crop never leaves the picture`() {
        assertEquals(0, CoverFit.fill(IntSize(1000, 2000), 1000f, 500f, Offset(0.5f, 0f)).second.y)
        assertEquals(-1500, CoverFit.fill(IntSize(1000, 2000), 1000f, 500f, Offset(0.5f, 1f)).second.y)
    }
}
