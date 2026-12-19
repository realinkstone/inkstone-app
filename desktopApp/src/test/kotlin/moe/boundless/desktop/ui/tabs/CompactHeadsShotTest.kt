package moe.boundless.desktop.ui.tabs

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.history.HistoryPhase
import moe.boundless.feature.history.HistoryUiState
import moe.boundless.ui.app.history.HistoryScreen
import moe.boundless.ui.app.more.MoreLink
import moe.boundless.ui.app.more.MoreScreen
import moe.boundless.ui.mint.LocalCompactTops
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintTheme
import kotlin.test.Test

/** The tabs with the page heads left out, at phone size, into `build/ui-shots`, for a person to look at. */
@OptIn(ExperimentalTestApi::class)
class CompactHeadsShotTest {
    private val phone = Size(402f, 760f)

    @Test
    fun `updates without the big name`() =
        runSkikoComposeUiTest(phone) {
            setContent { CompositionLocalProvider(LocalCompactTops provides true) { UpdatesUnderTest(MintUpdatesFixtures.feed()) } }
            waitForIdle()
            shot("compact-updates")
        }

    @Test
    fun `more without the big name`() =
        runSkikoComposeUiTest(phone) {
            setContent {
                MintTheme(compactTops = true) {
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                        MoreScreen(
                            MoreLink.entries.toSet() - MoreLink.Moderation,
                            {},
                            "4.0.3 (1)",
                            onSearch = {},
                            contentPadding = PaddingValues(top = 54.dp, bottom = 90.dp),
                            animate = false,
                        )
                    }
                }
            }
            waitForIdle()
            shot("compact-more")
        }

    @Test
    fun `history empty without the big name`() =
        runSkikoComposeUiTest(phone) {
            setContent {
                MintTheme(compactTops = true) {
                    HistoryScreen(
                        HistoryUiState(phase = HistoryPhase.Ready),
                        {},
                        null,
                        contentPadding = PaddingValues(top = 54.dp),
                        animate = false,
                    )
                }
            }
            waitForIdle()
            shot("compact-history")
        }
}
