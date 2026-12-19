package moe.boundless.desktop.ui.common

import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The column rule every list, grid and shelf is laid out by (see [FitMath]), checked over every window width a desktop can have. */
class FitMathTest {
    private val gaps = listOf(0.0, 6.0, 8.0, 12.0, 16.0, 24.0)
    private val specs =
        listOf(
            FitSpec(132.dp, 190.dp),
            FitSpec(150.dp, 240.dp),
            FitSpec.around(180.dp),
            FitSpec.around(180.dp * 0.72f),
            FitSpec(420.dp, 640.dp),
            FitSpec(440.dp, 940.dp),
            FitSpec(340.dp, 600.dp),
            FitSpec(300.dp, 460.dp),
        )

    @Test
    fun `at every width from 360 to 3840 the columns fill the width to the pixel`() {
        for (spec in specs) {
            for (gap in gaps) {
                for (width in 360..3840) {
                    val columns = FitMath.columns(width.toDouble(), spec.rule(gap.dp))
                    for (density in listOf(1, 2)) {
                        val pixels = width * density
                        val gapPx = (gap * density).toInt()
                        val sizes = FitMath.sizes(pixels, columns, gapPx)
                        val used = sizes.sum() + gapPx * (columns - 1)
                        assertEquals(columns, sizes.size)
                        assertTrue(
                            abs(used - pixels) <= 1,
                            "$spec gap $gap width $width x$density: ${sizes.size} columns use $used of $pixels",
                        )
                        assertTrue(sizes.max() - sizes.min() <= 1, "tiles differ by more than a pixel at $width: $sizes")
                    }
                }
            }
        }
    }

    @Test
    fun `no tile is ever wider than the cap`() {
        for (spec in specs) {
            for (gap in gaps) {
                for (width in 360..3840) {
                    val columns = FitMath.columns(width.toDouble(), spec.rule(gap.dp))
                    val tile = FitMath.tile(width.toDouble(), columns, gap)
                    assertTrue(
                        tile <= spec.max.value + 1e-6,
                        "$spec gap $gap width $width: tile $tile passes the cap with $columns columns",
                    )
                }
            }
        }
    }

    @Test
    fun `no tile is narrower than the minimum while the cap is wide enough to allow it`() {
        for (spec in specs) {
            for (gap in gaps) {
                val reach = (spec.max.value - gap) / 2
                // A cap under twice the minimum can leave a window between one wide tile and two narrow ones: the cap wins there.
                val floor = minOf(spec.min.value.toDouble(), reach)
                for (width in spec.min.value.toInt()..3840) {
                    val columns = FitMath.columns(width.toDouble(), spec.rule(gap.dp))
                    val tile = FitMath.tile(width.toDouble(), columns, gap)
                    assertTrue(tile >= floor - 1e-6, "$spec gap $gap width $width: tile $tile is under $floor with $columns columns")
                }
            }
        }
    }

    @Test
    fun `a wider window never has fewer columns`() {
        for (spec in specs) {
            var before = 0
            for (width in 360..3840) {
                val columns = FitMath.columns(width.toDouble(), spec.rule(12.dp))
                assertTrue(columns >= before, "$spec: $columns columns at $width after $before")
                before = columns
            }
        }
    }

    @Test
    fun `the number of columns follows the minimum tile and the cap adds columns past it`() {
        val spec = FitSpec(150.dp, 240.dp)
        val rule = spec.rule(12.dp)
        assertEquals(1, FitMath.columns(200.0, rule))
        assertEquals(1, FitMath.columns(240.0, rule))
        // One column of 241 would pass the cap, so the second column arrives before the minimum asks for it.
        assertEquals(2, FitMath.columns(241.0, rule))
        assertEquals(2, FitMath.columns(360.0, rule))
        assertEquals(7, FitMath.columns(1200.0, rule))
        assertTrue(FitMath.tile(1200.0, 7, 12.0) in 150.0..240.0)
    }

    @Test
    fun `a window with no width or no tile rule still has one column`() {
        assertEquals(1, FitMath.columns(0.0, FitSpec(150.dp, 240.dp).rule(12.dp)))
        assertEquals(1, FitMath.columns(-40.0, FitSpec(150.dp, 240.dp).rule(12.dp)))
        assertEquals(1, FitMath.columns(500.0, FitMath.Rule(minTile = 0.0, maxTile = 0.0, gap = 12.0)))
        assertEquals(listOf(0), FitMath.sizes(-5, 0, 12))
    }

    @Test
    fun `the pixels that do not divide go to the first tiles one each`() {
        assertEquals(listOf(100, 100, 100), FitMath.sizes(324, 3, 12))
        assertEquals(listOf(101, 100), FitMath.sizes(213, 2, 12))
        assertEquals(listOf(34, 33, 33), FitMath.sizes(100, 3, 0))
        // A shelf's tile past its first screen repeats the pattern, so every screenful fills the row.
        assertEquals(FitMath.sizes(213, 2, 12), List(2) { FitMath.sizeAt(it + 2, 213, 2, 12) })
    }

    @Test
    fun `the cap wins over the minimum when the two cannot both hold`() {
        // Between one tile too wide and two too narrow, the tile stays under the cap.
        val rule = FitMath.Rule(minTile = 150.0, maxTile = 200.0, gap = 12.0)
        val columns = FitMath.columns(300.0, rule)
        assertEquals(2, columns)
        assertTrue(FitMath.tile(300.0, columns, 12.0) <= 200.0)
    }

    @Test
    fun `a shelf with enough tiles is the plain rule over the whole width`() {
        for (spec in specs) {
            for (width in 360..3840 step 7) {
                val rule = spec.rule(12.dp)
                val shelf = FitMath.shelf(width.toDouble(), rule, count = 500)
                assertEquals(FitMath.columns(width.toDouble(), rule), shelf.columns)
                assertEquals(width.toDouble(), shelf.width, 1e-6, "$spec at $width")
            }
        }
    }

    @Test
    fun `a shelf with few tiles stretches them to fill the row, and stops at the cap`() {
        val rule = FitSpec(132.dp, 190.dp).rule(12.dp)
        // Ten tiles over 1920 are 183 each: the row is full.
        val ten = FitMath.shelf(1920.0, rule, count = 10)
        assertEquals(10, ten.columns)
        assertEquals(1920.0, ten.width, 1e-6)
        // Three tiles over 1920 would be 632 each, so they stop at the cap and the row is as wide as three capped tiles and two gaps.
        val three = FitMath.shelf(1920.0, rule, count = 3)
        assertEquals(3, three.columns)
        assertEquals(3 * 190.0 + 2 * 12.0, three.width, 1e-6)
        // One tile is one column, and never more than the cap.
        val one = FitMath.shelf(1920.0, rule, count = 1)
        assertEquals(1, one.columns)
        assertEquals(190.0, one.width, 1e-6)
        // A shelf of nothing is still one column wide.
        assertEquals(1, FitMath.shelf(1920.0, rule, count = 0).columns)
    }

    @Test
    fun `a short shelf never has a tile wider than the cap at any width`() {
        for (spec in specs) {
            for (count in listOf(1, 2, 3, 5, 8, 10, 14)) {
                for (width in 360..3840 step 5) {
                    val rule = spec.rule(12.dp)
                    val shelf = FitMath.shelf(width.toDouble(), rule, count)
                    val tile = FitMath.tile(shelf.width, shelf.columns, 12.0)
                    assertTrue(tile <= spec.max.value + 1e-6, "$spec: $count tiles at $width make a tile of $tile")
                    assertTrue(shelf.width <= width + 1e-6)
                    assertTrue(shelf.columns <= maxOf(1, count))
                }
            }
        }
    }

    @Test
    fun `the spec reads its columns from a width in dp`() {
        val spec = FitSpec(132.dp, 190.dp)
        assertEquals(FitMath.columns(1500.0, spec.rule(12.dp)), spec.columns(1500.dp, 12.dp))
        assertEquals(10, spec.columns(1500.dp, 12.dp))
    }
}
