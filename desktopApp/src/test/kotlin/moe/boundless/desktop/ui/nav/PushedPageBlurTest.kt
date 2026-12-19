package moe.boundless.desktop.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.common.ConfirmDialog
import moe.boundless.desktop.ui.common.EdgeBlurPolicy
import moe.boundless.desktop.ui.common.LocalEdgeBlur
import moe.boundless.desktop.ui.data.PageWindow
import moe.boundless.desktop.ui.settings.listEdgeFade
import org.jetbrains.skia.Bitmap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.jetbrains.skia.Color as SkColor

/**
 * A pushed page holds controls that stay in place (the Merge button at the foot of Merge Duplicates, a search field, a toolbar), and
 * the progressive blur records and replays whatever sits under it. So the page puts no blur over its content as a whole and the soft
 * edge belongs to the scrolling container; a control kept beside that container is not in the layer the blur records. The proof draws
 * the same page with the blur and with the painted fade and reads the pixels of the control: they must not differ.
 */
@OptIn(ExperimentalTestApi::class)
class PushedPageBlurTest {
    private val blurOn = EdgeBlurPolicy(store = null, drawsOnProcessor = false, supported = { true })
    private val painted = EdgeBlurPolicy(store = null, drawsOnProcessor = false, supported = { false })

    private class Shot(
        val bitmap: Bitmap,
        val bounds: Map<String, DpRect>,
        val density: Float,
    ) {
        fun left(tag: String) = (bounds.getValue(tag).left.value * density).toInt()

        fun right(tag: String) = (bounds.getValue(tag).right.value * density).toInt()

        fun top(tag: String) = (bounds.getValue(tag).top.value * density).toInt()

        fun bottom(tag: String) = (bounds.getValue(tag).bottom.value * density).toInt()

        fun red(
            x: Int,
            y: Int,
        ) = SkColor.getR(bitmap.getColor(x, y))

        /** The spread of the red channel over [count] rows from [from] at [x]: 255 for sharp white and black stripes. */
        fun contrast(
            x: Int,
            from: Int,
            count: Int,
        ): Int {
            val reds = (from until from + count).map { red(x, it) }
            return reds.max() - reds.min()
        }

        fun samePixels(
            other: Shot,
            left: Int,
            top: Int,
            right: Int,
            bottom: Int,
        ): Boolean {
            for (y in top until bottom) {
                for (x in left until right) {
                    if (bitmap.getColor(x, y) != other.bitmap.getColor(x, y)) return false
                }
            }
            return true
        }
    }

    private fun render(
        policy: EdgeBlurPolicy,
        tags: List<String>,
        page: @Composable () -> Unit,
    ): Shot {
        lateinit var shot: Shot
        runComposeUiTest {
            var density = 1f
            setContent {
                CompositionLocalProvider(LocalEdgeBlur provides policy, LocalDensity provides Density(1f)) {
                    PageWindow(width = 700.dp, height = 520.dp) {
                        density = LocalDensity.current.density
                        PushedPage("A page") { page() }
                    }
                }
            }
            waitForIdle()
            val bounds = tags.associateWith { onNodeWithTag(it).getBoundsInRoot() }
            shot = Shot(onRoot().captureToImage().asSkiaBitmap(), bounds, density)
        }
        return shot
    }

    @Composable
    private fun Bar() {
        Box(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .background(Color(BAR_COLOR))
                .testTag(BAR),
            contentAlignment = Alignment.Center,
        ) {
            Text("Merge 3 titles", color = Color.White)
        }
    }

    @Composable
    private fun Stripes(modifier: Modifier) {
        Box(
            modifier.drawBehind {
                var y = 0f
                var white = true
                while (y < size.height) {
                    drawRect(if (white) Color.White else Color.Black, Offset(0f, y), Size(size.width, STRIPE))
                    y += STRIPE
                    white = !white
                }
            },
        )
    }

    @Test
    fun `a bar beside the scrolling list is drawn the same with the blur and with the painted fade`() {
        val page: @Composable () -> Unit = {
            Column(Modifier.fillMaxSize()) {
                val list = rememberLazyListState()
                LazyColumn(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .listEdgeFade(list)
                        .testTag(LIST),
                    state = list,
                ) {
                    items(ROWS, key = { it }) { row ->
                        Box(Modifier.fillMaxWidth().height(4.dp).background(if (row % 2 == 0) Color.White else Color.Black))
                    }
                }
                Bar()
            }
        }
        val tags = listOf(LIST, BAR)
        val blurred = render(blurOn, tags, page)
        val plain = render(painted, tags, page)

        // The list does soften at its foot, and with the blur it is a blur and not the painted fade, so the comparison below is not empty.
        val x = blurred.left(LIST) + 100
        val from = blurred.bottom(LIST) - (40 * blurred.density).toInt()
        assertTrue(blurred.contrast(x, from, 8) < 255, "the foot of the list is blurred: ${blurred.contrast(x, from, 8)}")
        assertEquals(255, plain.contrast(x, from, 8), "the painted fade leaves the stripes there sharp")

        // The bar under the list is not in that layer: not one of its pixels differs.
        assertTrue(
            blurred.samePixels(plain, blurred.left(BAR), blurred.top(BAR), blurred.right(BAR), blurred.bottom(BAR)),
            "the bar is the same with the blur on and off",
        )
    }

    @Test
    fun `a page that does not scroll puts no blur over its content`() {
        val page: @Composable () -> Unit = {
            Column(Modifier.fillMaxSize()) {
                Stripes(Modifier.weight(1f).fillMaxWidth().testTag(BODY))
                Bar()
            }
        }
        val tags = listOf(BODY, BAR)
        val blurred = render(blurOn, tags, page)
        val plain = render(painted, tags, page)
        assertTrue(
            blurred.samePixels(plain, blurred.left(BODY), blurred.top(BODY), blurred.right(BODY), blurred.bottom(BAR)),
            "the body and the bar are drawn as they are: the page blurs nothing of its own",
        )
        assertEquals(255, blurred.contrast(blurred.left(BODY) + 100, blurred.bottom(BODY) - 8, 8), "the foot of the body is sharp")
    }

    @Test
    fun `a dialog over the page only dims it and the bar at its foot is not blurred`() {
        val page: @Composable () -> Unit = {
            Column(Modifier.fillMaxSize()) {
                Stripes(Modifier.weight(1f).fillMaxWidth().testTag(BODY))
                Bar()
            }
            ConfirmDialog("Merge 3 titles?", "They become one.", "Merge", {}, {})
        }
        val tags = listOf(BODY, BAR)
        val blurred = render(blurOn, tags, page)
        val plain = render(painted, tags, page)

        // The dialog is open and has dimmed the page: the bar is darker than its own color.
        val x = blurred.left(BAR) + 4
        val y = blurred.top(BAR) + 4
        assertTrue(blurred.red(x, y) < BAR_RED, "the dialog dims the bar: ${blurred.red(x, y)}")

        // Behind the dialog the page is not run through the blur: not one pixel of the bar, the Merge button of a page, differs.
        assertTrue(
            blurred.samePixels(plain, blurred.left(BAR), blurred.top(BAR), blurred.right(BAR), blurred.bottom(BAR)),
            "the bar is the same with the blur on and off while a dialog is open",
        )
        // Nor is the foot of the body, which the dialog's card does not reach.
        assertTrue(
            blurred.samePixels(plain, blurred.left(BODY), blurred.bottom(BODY) - FOOT, blurred.right(BODY), blurred.bottom(BODY)),
            "the foot of the body is the same with the blur on and off while a dialog is open",
        )
    }

    private companion object {
        const val LIST = "page.list"
        const val BODY = "page.body"
        const val BAR = "page.bar"
        const val ROWS = 300
        const val STRIPE = 4f
        const val BAR_COLOR = 0xFFCC3355
        const val BAR_RED = 0xCC
        const val FOOT = 60
    }
}
