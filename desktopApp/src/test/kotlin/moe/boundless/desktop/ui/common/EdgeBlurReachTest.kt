package moe.boundless.desktop.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.jetbrains.skia.Bitmap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.Color as SkColor

/**
 * A list that has something pinned just under its top fade (the chapters header of a title page) lets the blur end where the fade ends,
 * so the pinned header is never blurred.
 */
@OptIn(ExperimentalTestApi::class)
class EdgeBlurReachTest {
    private val policy = EdgeBlurPolicy(store = null, drawsOnProcessor = false, supported = { true })

    @Test
    fun `without a reach the band is the fade and the blur is gone where the fade ends`() {
        val edge = BlurEdge.scrolling(fadeDp = 64f, clearDp = 40f, reachDp = 0f)
        assertEquals(64f, edge.spanDp)
        assertEquals(0f, EdgeBlurSpec.position(distance = 64f, clear = 40f, span = edge.spanDp, blurs = 3))
        assertEquals(64f, EdgeBlurSpec.spanFor(64f, 0f))
        assertEquals(1f, EdgeBlurSpec.spanFor(0.2f, 0f), "a fade of nothing still leaves a band a pixel deep")
    }

    @Test
    fun `with the usual reach the blur goes past the fade`() {
        val edge = BlurEdge.scrolling(fadeDp = 64f, clearDp = 40f)
        assertEquals(EdgeBlurSpec.spanFor(64f), edge.spanDp)
        assertTrue(edge.spanDp > 64f)
        assertTrue(EdgeBlurSpec.position(distance = 64f, clear = 40f, span = edge.spanDp, blurs = 3) > 0f)
        assertEquals(EdgeBlurSpec.MAX_SPAN_DP, edge.spanDp)
    }

    @Test
    fun `a pinned header under the top fade is sharp where the blur has no reach`() {
        val noReach = render(Density(1f), reach = 0.dp)
        val usual = render(Density(1f), reach = EdgeBlurSpec.REACH_DP.dp)
        // 64 px is where the fade ends and a pinned header would start.
        assertEquals(255, noReach.contrast(64, 8), "the stripes just under the fade are sharp")
        assertEquals(255, noReach.contrast(100, 8), "and so are those further down")
        assertTrue(usual.contrast(64, 8) < 255, "with the usual reach they would be blurred: ${usual.contrast(64, 8)}")
        assertTrue(noReach.contrast(46, 8) < 255, "the blur is on inside the fade: ${noReach.contrast(46, 8)}")
    }

    private fun render(
        density: Density,
        reach: Dp,
    ): Bitmap {
        lateinit var bitmap: Bitmap
        runComposeUiTest {
            setContent {
                CompositionLocalProvider(LocalEdgeBlur provides policy, LocalDensity provides density) {
                    Box(
                        Modifier
                            .size(200.dp, 300.dp)
                            .progressiveFadingEdges(topOpaqueFrom = 64.dp, topClearUntil = 40.dp, topReach = reach)
                            .drawBehind {
                                var y = 0f
                                var white = true
                                while (y < size.height) {
                                    drawRect(if (white) Color.White else Color.Black, Offset(0f, y), Size(size.width, 4f))
                                    y += 4f
                                    white = !white
                                }
                            },
                    )
                }
            }
            bitmap = onRoot().captureToImage().asSkiaBitmap()
        }
        return bitmap
    }

    private fun Bitmap.contrast(
        from: Int,
        count: Int,
    ): Int {
        val reds = (from until from + count).map { SkColor.getR(getColor(100, it)) }
        return reds.max() - reds.min()
    }
}
