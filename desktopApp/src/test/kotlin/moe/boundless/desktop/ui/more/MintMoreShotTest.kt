package moe.boundless.desktop.ui.more

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.shot
import moe.boundless.ui.app.more.MoreLink
import moe.boundless.ui.app.more.MoreScreen
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintTheme
import kotlin.test.Test

/** The Mint More hub at phone size, top and scrolled, into `build/ui-shots`. */
@OptIn(ExperimentalTestApi::class)
class MintMoreShotTest {
    @Test
    fun `more top and scrolled`() =
        runSkikoComposeUiTest(Size(844f, 874f)) {
            val all = MoreLink.entries.toSet() - MoreLink.Moderation
            setContent {
                MintTheme {
                    Row(
                        Modifier.fillMaxSize().background(MintColors.Ink).padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        Box(Modifier.size(402.dp, 854.dp)) {
                            MoreScreen(
                                all,
                                {},
                                "4.0.0 (190)",
                                onSearch = {},
                                notes = mapOf(MoreLink.CheckForUpdates to "4.0.1"),
                                contentPadding = PaddingValues(top = 54.dp, bottom = 90.dp),
                                animate = false,
                            )
                        }
                        Box(Modifier.size(402.dp, 854.dp)) {
                            MoreScreen(
                                all,
                                {},
                                "4.0.0 (190)",
                                onSearch = {},
                                notes = mapOf(MoreLink.CheckForUpdates to "4.0.1"),
                                contentPadding = PaddingValues(top = 54.dp, bottom = 90.dp),
                                animate = false,
                                listState = rememberLazyListState(initialFirstVisibleItemIndex = 7),
                            )
                        }
                    }
                }
            }
            waitForIdle()
            shot("mint-more")
        }
}
