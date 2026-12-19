package moe.boundless.core.model.design

import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AmbientFieldTest {
    private val width = 412.0
    private val height = 892.0
    private val stepMicros = 250_000L

    private fun moved(
        a: AmbientPoint,
        b: AmbientPoint,
    ): Double = hypot(a.x - b.x, a.y - b.y)

    @Test
    fun `the four blobs sit where the Dart field puts them at 0 point 2`() {
        val centers = AmbientField.centers(width, height, 0.2)
        assertEquals(4, centers.size)
        val expected =
            listOf(
                244.1945005047435 to 710.5353000179213,
                88.44941458591903 to 536.7489441080288,
                167.80549949525647 to 224.10373592951117,
                323.55058541408096 to 713.3266111480846,
            )
        for (i in 0 until 4) {
            assertEquals(expected[i].first, centers[i].x, 1e-9, "x of blob $i")
            assertEquals(expected[i].second, centers[i].y, 1e-9, "y of blob $i")
        }
    }

    @Test
    fun `the static frame is the field at 0 point 2`() {
        assertEquals(0.2, AmbientField.STATIC_TIME)
        assertEquals(AmbientField.centers(width, height, 0.2), AmbientField.centers(width, height))
    }

    @Test
    fun `a blob radius is 0 point 32 of the short side plus 330`() {
        assertEquals(461.84, AmbientField.radius(width, height), 1e-9)
        assertEquals(461.84, AmbientField.radius(height, width), 1e-9)
    }

    @Test
    fun `the clock starts where the field has always started`() {
        assertEquals(0.2, AmbientField.time(0L), 1e-12)
    }

    @Test
    fun `the clock runs one turn in 48 seconds`() {
        assertEquals(1.2, AmbientField.time(48_000_000L), 1e-12)
    }

    @Test
    fun `the wrap lands exactly where the field repeats`() {
        // 0.2 + t reaches 10 at 470.4 s of awake time.
        val wrap = 470_400_000L
        val before = AmbientField.time(wrap - 1)
        val after = AmbientField.time(wrap)
        assertTrue(before > 9.99, "before $before")
        assertTrue(after < 0.01, "after $after")
        val a = AmbientField.centers(width, height, before)
        val b = AmbientField.centers(width, height, after)
        for (i in 0 until 4) {
            assertTrue(moved(a[i], b[i]) < 0.01, "blob $i moved ${moved(a[i], b[i])}")
        }
    }

    @Test
    fun `no blob jumps between two timer steps however long it runs`() {
        var previous = AmbientField.centers(width, height, AmbientField.time(0L))
        var worst = 0.0
        var at = stepMicros
        while (at <= 1_000_000_000L) {
            val next = AmbientField.centers(width, height, AmbientField.time(at))
            for (i in next.indices) worst = maxOf(worst, moved(next[i], previous[i]))
            previous = next
            at += stepMicros
        }
        // A normal step moves a blob 4 to 7.7 pt. The old wrap at 1.0 moved one 459 pt.
        assertTrue(worst < 8.0, "jumped $worst pt")
    }

    @Test
    fun `tilt shifts every blob by the same amount`() {
        val flat = AmbientField.centers(width, height, 0.4)
        val tilted = AmbientField.centers(width, height, 0.4, shiftX = 12.0, shiftY = -7.0)
        for (i in 0 until 4) {
            assertEquals(flat[i].x + 12.0, tilted[i].x, 1e-9)
            assertEquals(flat[i].y - 7.0, tilted[i].y, 1e-9)
        }
    }

    @Test
    fun `a blob color fades from the peak alpha to nothing`() {
        val colors = AmbientField.blobColors(AccentPalettes.boundless.brand[1])
        assertEquals(listOf(15, 11, 5, 1, 0), colors.map { Argb.alpha(it) })
        assertEquals(AmbientField.stops.size, colors.size)
        for (color in colors) assertEquals(AccentPalettes.boundless.brand[1] and 0x00FFFFFF, color and 0x00FFFFFF)
    }

    @Test
    fun `the falloff constants equal the Dart ones`() {
        assertEquals(listOf(1.0, 0.76, 0.32, 0.08, 0.0), AmbientField.falloff)
        assertEquals(listOf(0.0, 0.25, 0.5, 0.75, 1.0), AmbientField.stops)
        assertEquals(0.058, AmbientField.BLOB_ALPHA)
        assertEquals(4, AmbientField.BLOB_COUNT)
    }
}
