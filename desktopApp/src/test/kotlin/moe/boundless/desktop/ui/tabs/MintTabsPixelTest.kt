package moe.boundless.desktop.ui.tabs

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintTheme
import moe.boundless.ui.mint.MonoTabs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What the Mint tabs put on the screen, read from the pixels: the rule under the picked tab must be whole rows in the full accent. */
@OptIn(ExperimentalTestApi::class)
class MintTabsPixelTest {
    @Test
    fun `the rule under the picked tab is two whole rows in the full accent`() =
        runComposeUiTest {
            setContent {
                MintTheme {
                    Box(Modifier.size(320.dp, 80.dp)) {
                        MonoTabs(listOf("Week", "Month", "All time"), "Week", { it }, {})
                    }
                }
            }
            waitForIdle()
            val pixels = onRoot().captureToImage().toPixelMap()
            val accent = MintColors.Gold.toArgb()

            fun columnsOf(
                y: Int,
                argb: Int,
            ) = (0 until pixels.width).count { pixels[it, y].toArgb() == argb }

            val full = (0 until pixels.height).filter { columnsOf(it, accent) >= 10 }
            assertEquals(2, full.size, "rows drawn in the full accent")
            assertEquals(full[0] + 1, full[1], "the two rows touch")
            // No row under the tab is the accent blended into the page: the half bright smear of a stroke on a pixel edge.
            val page = MintColors.Page.toArgb()
            val smeared =
                (0 until pixels.height).filter { y ->
                    y !in full &&
                        (0 until pixels.width).any { x ->
                            val c = pixels[x, y]
                            c.toArgb() != page && c.red > 0.3f && c.green > 0.25f && c.blue < c.green && c.red > c.blue * 1.5f
                        }
                }
            assertTrue(smeared.isEmpty(), "rows with a blended accent: $smeared")
        }
}
