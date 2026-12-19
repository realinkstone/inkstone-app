package moe.boundless.core.model.translation

import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TextFitTest {
    /** A monospace font: each character is 0.5 em wide and a line is 1.2 em tall; words wrap at spaces. */
    private object Mono : TextMetrics {
        override fun widthOf(
            piece: String,
            size: Double,
        ): Double = piece.length * size * 0.5

        override fun heightOf(
            text: String,
            size: Double,
            width: Double,
        ): Double {
            var lines = 1
            var used = 0.0
            for (word in text.split(' ')) {
                val w = widthOf(word, size)
                val space = if (used == 0.0) 0.0 else size * 0.5
                if (used + space + w <= width || used == 0.0) {
                    used += space + w
                } else {
                    lines++
                    used = w
                }
            }
            return ceil(lines * size * 1.2)
        }
    }

    @Test
    fun `short text takes the biggest size`() {
        assertEquals(30.0, TextFit.fontSize("Hi", 200.0, 100.0, Mono, maxSize = 30.0))
    }

    @Test
    fun `the size falls until the text fits`() {
        val size = TextFit.fontSize("One two three four five six seven eight", 100.0, 60.0, Mono, maxSize = 40.0)!!
        assertTrue(size < 40.0 && size >= 7.0)
        assertTrue(Mono.heightOf("One two three four five six seven eight", size, 100.0) <= 60.0)
    }

    @Test
    fun `a box too small at the minimum gives nothing`() {
        assertNull(TextFit.fontSize("A long sentence that cannot fit in a tiny box at all", 20.0, 10.0, Mono, maxSize = 20.0))
    }

    @Test
    fun `no words are broken when a size keeps them whole`() {
        val size = TextFit.fontSize("Extraordinary", 70.0, 200.0, Mono, maxSize = 30.0)!!
        assertTrue(Mono.widthOf("Extraordinary", size) <= 70.0)
    }

    @Test
    fun `the solver keeps the preferred box when the text is comfortable there`() {
        val fit = TextFit.solve("Hello", 120.0, 60.0, 240.0, 120.0, Mono, maxSize = 24.0, comfortSize = 12.0)
        assertEquals(120.0, fit.boxWidth)
        assertEquals(60.0, fit.boxHeight)
        assertTrue(fit.wordsWhole && !fit.truncated)
    }

    @Test
    fun `the solver grows the box when the text would be small`() {
        val text = "Considerable amounts of words need more room than this"
        val fit = TextFit.solve(text, 60.0, 40.0, 200.0, 140.0, Mono, maxSize = 24.0, comfortSize = 12.0)
        assertTrue(fit.boxWidth > 60.0)
        assertTrue(fit.size >= 12.0)
        assertTrue(fit.wordsWhole && !fit.truncated)
    }

    @Test
    fun `a word wider than the largest box breaks only as a last resort`() {
        val fit = TextFit.solve("Supercalifragilistic", 40.0, 40.0, 60.0, 60.0, Mono, maxSize = 20.0, comfortSize = 12.0, minSize = 6.0)
        assertFalse(fit.wordsWhole)
        assertNotNull(fit)
    }

    @Test
    fun `cjk text has no words to keep whole`() {
        val fit = TextFit.solve("これはとても長い日本語の文章です", 60.0, 60.0, 90.0, 90.0, Mono, maxSize = 20.0, comfortSize = 10.0)
        assertTrue(fit.size > 0)
    }
}
