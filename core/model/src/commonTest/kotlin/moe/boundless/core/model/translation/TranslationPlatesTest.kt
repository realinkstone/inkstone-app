package moe.boundless.core.model.translation

import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TranslationPlatesTest {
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
            return ceil(lines * size * TranslationPlates.LINE_HEIGHT)
        }
    }

    private val image = TextRect(0.0, 0.0, 1000.0, 1500.0)

    private fun page(
        vararg bubbles: Bubble,
        translated: List<String>,
    ) = PageTranslation("fr", "en", 0.66, bubbles.toList(), translated, 1000, 1500)

    private fun bubble(
        rect: TextRect = TextRect(0.2, 0.2, 0.5, 0.25),
        flat: Boolean = true,
        background: Int? = 0xFFFFFFFF.toInt(),
        room: TextRect? = null,
    ) = Bubble("Bonjour", rect, 0.03, vertical = false, background = background, flat = flat, room = room)

    @Test
    fun `a bubble with no translation gets no plate`() {
        assertTrue(TranslationPlates.layout(page(bubble(), translated = listOf("  ")), image, Mono).isEmpty())
        assertTrue(TranslationPlates.layout(page(bubble(), translated = emptyList()), image, Mono).isEmpty())
    }

    @Test
    fun `an even bubble is covered in its own color and the text is dark on light`() {
        val plate = TranslationPlates.layout(page(bubble(), translated = listOf("Hello there")), image, Mono).single()
        assertEquals(0xFFFFFFFF.toInt(), plate.fill)
        assertEquals(0xFF16161A.toInt(), plate.ink)
        assertFalse(plate.rtl)
        assertTrue(plate.rect.left <= plate.textBox.left && plate.rect.right >= plate.textBox.right)
    }

    @Test
    fun `an uneven bubble is covered with the dark wash and the text is light`() {
        val plate = TranslationPlates.layout(page(bubble(flat = false), translated = listOf("Hello there")), image, Mono).single()
        assertEquals(TranslationPlates.WASH, plate.fill)
        assertEquals(0xFFFFFFFF.toInt(), plate.ink)
    }

    @Test
    fun `a plate stays on the page`() {
        val edge = bubble(rect = TextRect(0.0, 0.0, 0.2, 0.04))
        val plate = TranslationPlates.layout(page(edge, translated = listOf("A rather long line of translated text")), image, Mono).single()
        assertTrue(plate.textBox.left >= 0.0 && plate.textBox.top >= 0.0)
        assertTrue(plate.textBox.right <= image.right && plate.textBox.bottom <= image.bottom)
    }

    @Test
    fun `a measured room is used edge to edge`() {
        val room = TextRect(0.1, 0.15, 0.6, 0.35)
        val plain = TranslationPlates.layout(page(bubble(), translated = listOf("Hello there friend")), image, Mono).single()
        val measured = TranslationPlates.layout(page(bubble(room = room), translated = listOf("Hello there friend")), image, Mono).single()
        assertTrue(measured.rect.width > plain.rect.width)
        assertEquals(100.0, measured.rect.left, 1e-6)
    }

    @Test
    fun `a bubble with a measured room that is uneven ignores the room`() {
        val room = TextRect(0.1, 0.15, 0.6, 0.35)
        val plate = TranslationPlates.layout(page(bubble(flat = false, room = room), translated = listOf("Hello")), image, Mono).single()
        assertTrue(plate.rect.left > 100.0)
    }

    @Test
    fun `right to left text is marked`() {
        val plate = TranslationPlates.layout(page(bubble(), translated = listOf("مرحبا بالعالم")), image, Mono).single()
        assertTrue(plate.rtl)
    }

    @Test
    fun `the rect helpers grow shift and union`() {
        val r = TextRect(10.0, 10.0, 30.0, 20.0)
        assertEquals(TextRect(8.0, 8.0, 32.0, 22.0), r.inflate(2.0))
        assertEquals(TextRect(12.0, 13.0, 32.0, 23.0), r.shift(2.0, 3.0))
        assertEquals(10.0, r.shortestSide)
        assertEquals(TextRect(0.0, 10.0, 30.0, 40.0), r.union(TextRect(0.0, 30.0, 5.0, 40.0)))
    }
}
