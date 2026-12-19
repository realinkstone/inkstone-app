package moe.boundless.ui.app.community

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import moe.boundless.ui.mint.LocalMintDesktop
import moe.boundless.ui.mint.MintTheme
import org.jetbrains.skia.Image
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** A Community page in a wide desktop window puts its title in a pane and keeps its rows to a readable width. */
@OptIn(ExperimentalTestApi::class)
class WideCommunityPageTest {
    @Test
    fun `a community page lays out wide at 1280 1440 and 1920`() {
        for (width in listOf(1280, 1440, 1920)) {
            runSkikoComposeUiTest(Size((width - 220).toFloat(), 800f)) {
                setContent {
                    CompositionLocalProvider(LocalDensity provides Density(1f), LocalMintDesktop provides true) {
                        MintTheme {
                            CommunityPage("Community", onBack = {}, animate = false) {
                                CommunityRows(
                                    (1..6).toList(),
                                ) { _, n -> CommunityRow("Reader number $n", Modifier, note = "Read 12 chapters today") }
                            }
                        }
                    }
                }
                waitForIdle()
                onNodeWithText("Reader number 1").assertIsDisplayed()
                val row = onNodeWithText("Reader number 1").getUnclippedBoundsInRoot()
                assertTrue(row.left > 200.dp, "the rows stand beside the title pane: ${row.left}")
                val bitmap = onRoot().captureToImage().asSkiaBitmap()
                val data = Image.makeFromBitmap(bitmap).encodeToData()
                if (data != null) {
                    File("../../desktopApp/build/ui-shots").apply { mkdirs() }.resolve("wide-community-$width.png").writeBytes(data.bytes)
                }
            }
        }
    }
}
