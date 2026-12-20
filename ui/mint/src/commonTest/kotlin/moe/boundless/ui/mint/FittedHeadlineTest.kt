package moe.boundless.ui.mint

import kotlin.math.ceil
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FittedHeadlineTest {
    @Test
    fun `a row that fits at the largest size keeps it`() = assertEquals(120f, fittedRowSize(width = 400f, largest = 120f) { it * 2f })

    @Test
    fun `a long row shrinks in proportion to its overflow`() = assertEquals(40f, fittedRowSize(width = 400f, largest = 120f) { it * 10f })

    @Test
    fun `a row that rounds up letter by letter still ends inside the width`() {
        // 19 letters, each as wide as half the size rounded up to whole pixels, as a real row measures.
        val row = { size: Float -> 19f * ceil(size * 0.5f) }
        val size = fittedRowSize(width = 366f, largest = 120f, rowWidth = row)
        assertTrue(row(size) <= 366f, "the measured row is ${row(size)}, over 366")
        assertTrue(size > 36f, "the size $size shrank more than rounding asks for")
    }

    @Test
    fun `nothing measured keeps the largest size`() = assertEquals(120f, fittedRowSize(width = 400f, largest = 120f) { 0f })

    @Test
    fun `no width left gives no size and never loops`() = assertEquals(0f, fittedRowSize(width = 0f, largest = 120f) { it })
}

class MintInkTest {
    @Test
    fun `gold and other light accents take near black ink`() =
        assertEquals(
            MintColors.Night,
            mintInkOn(
                androidx.compose.ui.graphics
                    .Color(0xFFD9B25A),
            ),
        )

    @Test
    fun `the seal accent takes paper ink`() = assertEquals(MintColors.Paper, mintInkOn(MintColors.Gold))

    @Test
    fun `a deep accent takes paper ink`() =
        assertEquals(
            MintColors.Paper,
            mintInkOn(
                androidx.compose.ui.graphics
                    .Color(0xFF3B2A8F),
            ),
        )
}
