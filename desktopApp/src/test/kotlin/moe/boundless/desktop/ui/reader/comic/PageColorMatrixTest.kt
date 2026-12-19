package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.PageColorFilter
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PageColorMatrixTest {
    private fun apply(
        matrix: FloatArray,
        r: Float,
        g: Float,
        b: Float,
    ): Triple<Float, Float, Float> =
        Triple(
            matrix[0] * r + matrix[1] * g + matrix[2] * b + matrix[4],
            matrix[5] * r + matrix[6] * g + matrix[7] * b + matrix[9],
            matrix[10] * r + matrix[11] * g + matrix[12] * b + matrix[14],
        )

    private fun close(
        expected: Float,
        actual: Float,
    ) = assertTrue(abs(expected - actual) < 0.01f, "expected $expected but was $actual")

    @Test
    fun `no filter adds no matrix`() {
        assertNull(PageColorMatrix.of(ComicReaderSettings()))
    }

    @Test
    fun `one stage is that stage`() {
        val matrix = assertNotNull(PageColorMatrix.of(ComicReaderSettings(paperEffect = true)))
        assertEquals(20, matrix.size)
        assertEquals(PageColorFilter.PaperEffect.map { it.toFloat() }, matrix.toList())
    }

    @Test
    fun `invert flips a colour`() {
        val matrix = assertNotNull(PageColorMatrix.of(ComicReaderSettings(invert = true)))
        val (r, g, b) = apply(matrix, 255f, 0f, 100f)
        close(0f, r)
        close(255f, g)
        close(155f, b)
    }

    @Test
    fun `grayscale makes the three channels the same`() {
        val matrix = assertNotNull(PageColorMatrix.of(ComicReaderSettings(grayscale = true)))
        val (r, g, b) = apply(matrix, 200f, 100f, 50f)
        close(r, g)
        close(g, b)
    }

    @Test
    fun `the stages run in order with invert last`() {
        val settings = ComicReaderSettings(paperEffect = true, invert = true)
        val matrix = assertNotNull(PageColorMatrix.of(settings))
        // White through the paper cast keeps red at 255 and pulls blue to 214; invert then flips it.
        val (r, g, b) = apply(matrix, 255f, 255f, 255f)
        close(0f, r)
        close(255f - 244.8f, g)
        close(255f - 214.2f, b)
    }

    @Test
    fun `two inverts cancel out`() {
        val twice = assertNotNull(PageColorMatrix.combine(listOf(PageColorFilter.Invert, PageColorFilter.Invert)))
        val (r, g, b) = apply(twice, 12f, 130f, 240f)
        close(12f, r)
        close(130f, g)
        close(240f, b)
    }

    @Test
    fun `brightness and contrast combine with saturation`() {
        val settings = ComicReaderSettings(brightness = 120.0, contrast = 110.0, saturation = 50.0)
        val matrix = assertNotNull(PageColorMatrix.of(settings))
        val stages = PageColorFilter.stages(120.0, 110.0, 50.0, grayscale = false, invert = false, paperEffect = false)
        assertEquals(2, stages.size)
        // Saturation first, then brightness and contrast, on a grey the first stage leaves alone.
        val (r, _, _) = apply(matrix, 100f, 100f, 100f)
        close(100f * 1.1f * 1.2f + 128f * (1 - 1.1f), r)
    }

    @Test
    fun `the alpha row stays untouched`() {
        val matrix = assertNotNull(PageColorMatrix.of(ComicReaderSettings(invert = true, paperEffect = true, brightness = 130.0)))
        assertEquals(listOf(0f, 0f, 0f, 1f, 0f), matrix.toList().subList(15, 20))
    }

    @Test
    fun `no stages are no matrix`() {
        assertNull(PageColorMatrix.combine(emptyList()))
    }
}
