package moe.boundless.desktop.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import moe.boundless.desktop.ui.shot
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

/** The widths of window the layout is checked at, in dp. */
private val WIDTHS = listOf(720, 1000, 1280, 1600, 1920, 2560)
private const val GAP = 12

@OptIn(ExperimentalTestApi::class)
class FitLayoutTest {
    private fun atEveryWidth(block: ComposeUiTest.(Int) -> Unit) {
        for (width in WIDTHS) runComposeUiTest { block(width) }
    }

    private fun ComposeUiTest.bounds(tag: String): DpRect = onNodeWithTag(tag).getBoundsInRoot()

    private fun near(
        expected: Float,
        actual: Float,
        what: String,
    ) = assertTrue(abs(expected - actual) <= 1f, "$what: expected $expected but was $actual")

    private fun ComposeUiTest.grid(
        width: Int,
        spec: FitSpec,
        count: Int,
    ) = setContent {
        Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(width.dp, 900.dp)) {
            FitGrid(spec, Modifier.fillMaxSize().testTag("grid"), gapAcross = GAP.dp, gapDown = GAP.dp) {
                items(count, key = { it }) { Box(Modifier.testTag("t$it").fillMaxWidth().aspectRatio(2f / 3f)) }
            }
        }
    }

    @Test
    fun `a grid fills the width of every window with the same tile on every row`() =
        atEveryWidth { width ->
            val spec = FitSpec(150.dp, 240.dp)
            val columns = spec.columns(width.dp, GAP.dp)
            // Three whole rows and three tiles more, so the last row is not full.
            grid(width, spec, columns * 3 + 3)
            waitForIdle()

            val first = bounds("t0")
            near(0f, first.left.value, "$width: the first tile starts at the left edge")
            near(width.toFloat(), bounds("t${columns - 1}").right.value, "$width: the last tile of the row ends at the right edge")
            for (index in 1 until columns) {
                near(
                    GAP.toFloat(),
                    bounds("t$index").left.value - bounds("t${index - 1}").right.value,
                    "$width: the gap before tile $index",
                )
                near(first.width.value, bounds("t$index").width.value, "$width: tile $index is as wide as the first")
            }
            assertTrue(first.width.value <= 240.5f, "$width: the tile ${first.width} passes the cap")

            val second = bounds("t$columns")
            near(0f, second.left.value, "$width: the second row starts at the left edge")
            near(first.width.value, second.width.value, "$width: the second row keeps the tile width")
            near(GAP.toFloat(), second.top.value - first.bottom.value, "$width: the gap between rows")

            // The last row is partial: its tiles keep the width and sit at the left.
            val partial = bounds("t${columns * 3}")
            near(0f, partial.left.value, "$width: the last row starts at the left edge")
            near(first.width.value, partial.width.value, "$width: the last row keeps the tile width")
            near(first.width.value, bounds("t${columns * 3 + 2}").width.value, "$width: the last tile of the last row")
            // The row is as tall as the cover shape says.
            near(first.width.value * 1.5f, first.height.value, "$width: the row height follows the cover shape")
            if (width == 2560) shot("fit-grid-2560")
        }

    @Test
    fun `a wider window gets more columns and not bigger tiles`() {
        val spec = FitSpec(150.dp, 240.dp)
        var before = 0
        for (width in WIDTHS) {
            val columns = spec.columns(width.dp, GAP.dp)
            assertTrue(columns >= before, "$width has $columns columns after $before")
            before = columns
        }
        assertTrue(spec.columns(2560.dp, GAP.dp) >= 3 * spec.columns(720.dp, GAP.dp) - 1, "2560 is three and a half times 720")
    }

    @Test
    fun `a shelf shows as many tiles as fit and the first screenful ends at the edge`() =
        atEveryWidth { width ->
            val spec = FitSpec(132.dp, 190.dp)
            val columns = spec.columns(width.dp, GAP.dp)
            setContent {
                Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(width.dp, 400.dp)) {
                    FitShelf(spec, Modifier.testTag("shelf")) { widths ->
                        itemsIndexed(List(columns * 3) { it }, key = { _, it -> it }) { index, _ ->
                            Box(Modifier.testTag("s$index").width(widths.at(index)).aspectRatio(2f / 3f))
                        }
                    }
                }
            }
            waitForIdle()

            near(0f, bounds("s0").left.value, "$width: the shelf starts at the left edge")
            near(width.toFloat(), bounds("s${columns - 1}").right.value, "$width: $columns tiles end at the right edge")
            val tile = bounds("s0").width.value
            for (index in 1 until columns) {
                near(tile, bounds("s$index").width.value, "$width: shelf tile $index")
                near(GAP.toFloat(), bounds("s$index").left.value - bounds("s${index - 1}").right.value, "$width: shelf gap $index")
            }
            assertTrue(tile <= 190.5f, "$width: shelf tile $tile passes the cap")
        }

    @Test
    fun `a shelf with fewer tiles than columns stretches them up to the cap and starts at the left`() =
        runComposeUiTest {
            val spec = FitSpec(132.dp, 190.dp)
            val width = 1920
            val columns = spec.columns(width.dp, GAP.dp)
            setContent {
                Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(width.dp, 400.dp)) {
                    FitShelf(spec, count = 3) { widths ->
                        itemsIndexed(List(3) { it }, key = { _, it -> it }) { index, _ ->
                            Box(Modifier.testTag("f$index").width(widths.at(index)).aspectRatio(2f / 3f))
                        }
                    }
                }
            }
            waitForIdle()

            assertTrue(columns > 3)
            near(0f, bounds("f0").left.value, "the first tile")
            // Three tiles share 1920 dp at 630 each, which is past the cap: they stop at it instead of becoming posters.
            near(190f, bounds("f0").width.value, "a short shelf stops at the cap")
            near(190f, bounds("f2").width.value, "the last tile of a short shelf")
            near(0f, bounds("f1").left.value - bounds("f0").right.value - GAP, "the gap of a short shelf")
        }

    @Test
    fun `a short shelf that the cap allows fills the row to the edge`() =
        runComposeUiTest {
            val spec = FitSpec(132.dp, 400.dp)
            val width = 1000
            setContent {
                Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(width.dp, 400.dp)) {
                    FitShelf(spec, count = 3) { widths ->
                        itemsIndexed(List(3) { it }, key = { _, it -> it }) { index, _ ->
                            Box(Modifier.testTag("g$index").width(widths.at(index)).aspectRatio(2f / 3f))
                        }
                    }
                }
            }
            waitForIdle()

            // Three tiles of 325 fill the 1000 dp and stay under the cap of 400.
            near(0f, bounds("g0").left.value, "the first tile")
            near(width.toFloat(), bounds("g2").right.value, "three tiles end at the right edge")
        }
}
