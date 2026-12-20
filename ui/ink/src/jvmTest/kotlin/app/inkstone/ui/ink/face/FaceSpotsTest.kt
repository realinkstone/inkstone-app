package app.inkstone.ui.ink.face

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FaceSpotsTest {
    private fun near(
        a: Float,
        b: Float,
    ) = assertTrue(abs(a - b) <= 1f / 255f, "$a and $b")

    @Test
    fun `a saved spot reads back after a restart`() {
        val spots = FaceSpots()
        spots.put("mangafire", "https://a/berserk.jpg", Remembered(Subject(Offset(0.42f, 0.27f), 0.18f, 2), 360))
        spots.put("mangafire", "https://a/blank.jpg", Remembered(null, 240))
        val again = FaceSpots().apply { decode(spots.encode()) }
        val face = assertNotNull(again.known("mangafire", "https://a/berserk.jpg")?.subject)
        near(face.at.x, 0.42f)
        near(face.at.y, 0.27f)
        near(face.spread, 0.18f)
        assertEquals(2, face.faces)
        val blank = assertNotNull(again.known("mangafire", "https://a/blank.jpg"))
        assertNull(blank.subject)
        assertEquals(240, blank.width)
        assertNull(again.known("other", "https://a/berserk.jpg"))
    }

    @Test
    fun `a source never takes more than about a kilobyte`() {
        val spots = FaceSpots()
        repeat(500) { spots.put("big", "https://a/$it.jpg", Remembered(Subject(Offset(0.5f, 0.3f), 0.1f, 1), 360)) }
        val bytes = spots.encode()
        // 4 bytes of header, then the name, a count and 8 bytes a cover.
        assertEquals(4 + 1 + 3 + 1 + FaceSpots.PER_SOURCE * 8, bytes.size)
        assertTrue(FaceSpots.PER_SOURCE * 8 <= 1024)
        // The oldest went first; the newest stayed.
        assertNull(spots.known("big", "https://a/0.jpg"))
        assertNotNull(spots.known("big", "https://a/499.jpg"))
    }

    @Test
    fun `a used spot is kept over older ones`() {
        val spots = FaceSpots()
        repeat(FaceSpots.PER_SOURCE) { spots.put("s", "k$it", Remembered(null, 100)) }
        assertNotNull(spots.take("s", "k0"))
        spots.put("s", "new", Remembered(null, 100))
        assertNotNull(spots.known("s", "k0"))
        assertNull(spots.known("s", "k1"))
    }

    @Test
    fun `a file it cannot read is ignored`() {
        val spots = FaceSpots()
        spots.decode(byteArrayOf(1, 2, 3, 4, 5, 6, 7))
        assertNull(spots.known("s", "k"))
        val good = FaceSpots().apply { put("s", "k", Remembered(null, 100)) }.encode()
        spots.decode(good.copyOf(good.size - 3))
        assertNull(spots.known("s", "k"))
    }
}
