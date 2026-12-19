package moe.boundless.ui.app.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.back
import moe.boundless.ui.mint.FittedHeadline
import moe.boundless.ui.mint.LocalMintDesktop
import moe.boundless.ui.mint.MINT_DESKTOP_WIDE_DP
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintTopBar
import org.jetbrains.compose.resources.stringResource

private const val CONTENT_MAX_DP = 720

/**
 * A settings page in the Mint look: the bar with Back, the title set large, then [content] in the gutter, scrolling as one. Rows come
 * from the Mint kit (toggle, option, action, line rows and section labels).
 */
@Composable
public fun MintSettingsPage(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val direction = LocalLayoutDirection.current
    val desktop = LocalMintDesktop.current
    BoxWithConstraints(modifier.fillMaxSize().background(MintColors.Page), contentAlignment = Alignment.TopCenter) {
        if (desktop && maxWidth >= MINT_DESKTOP_WIDE_DP.dp) {
            WideSettingsPage(title, onBack, contentPadding, animate, maxWidth, content)
            return@BoxWithConstraints
        }
        Column(
            Modifier
                .widthIn(max = CONTENT_MAX_DP.dp)
                .fillMaxSize()
                .padding(
                    start = contentPadding.calculateStartPadding(direction),
                    end = contentPadding.calculateEndPadding(direction),
                    top = contentPadding.calculateTopPadding(),
                ),
        ) {
            MintTopBar("", onBack = onBack, backLabel = stringResource(Res.string.back))
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MintMetrics.Gutter),
            ) {
                FittedHeadline(title, Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp), largest = 56.sp, animate = animate)
                content()
                Spacer(Modifier.height(contentPadding.calculateBottomPadding() + 40.dp))
            }
        }
    }
}

/**
 * A settings page in a wide desktop window: the title set large in a pane of its own that stays put, the rows in a column beside it
 * that scrolls, both from the left edge, so the page uses the window instead of a phone wide strip in the middle.
 */
@Composable
private fun WideSettingsPage(
    title: String,
    onBack: (() -> Unit)?,
    contentPadding: PaddingValues,
    animate: Boolean,
    windowWidth: Dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val direction = LocalLayoutDirection.current
    Column(
        Modifier.fillMaxSize().padding(
            start = contentPadding.calculateStartPadding(direction),
            end = contentPadding.calculateEndPadding(direction),
            top = contentPadding.calculateTopPadding(),
        ),
    ) {
        MintTopBar("", onBack = onBack, backLabel = stringResource(Res.string.back))
        Row(Modifier.fillMaxSize().padding(horizontal = WIDE_GUTTER_DP.dp)) {
            val pane = (windowWidth * TITLE_PANE_SHARE).coerceIn(TITLE_PANE_MIN_DP.dp, TITLE_PANE_MAX_DP.dp)
            FittedHeadline(title, Modifier.width(pane).padding(top = 8.dp), largest = 72.sp, animate = animate)
            Spacer(Modifier.width(WIDE_GAP_DP.dp))
            Column(
                Modifier
                    .weight(1f)
                    .widthIn(max = WIDE_CONTENT_MAX_DP.dp)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
            ) {
                content()
                Spacer(Modifier.height(contentPadding.calculateBottomPadding() + 40.dp))
            }
        }
    }
}

private const val WIDE_GUTTER_DP = 48
private const val WIDE_GAP_DP = 64
private const val WIDE_CONTENT_MAX_DP = 880
private const val TITLE_PANE_SHARE = 0.28f
private const val TITLE_PANE_MIN_DP = 260
private const val TITLE_PANE_MAX_DP = 440

/** A row of a Mint settings page that opens another page, given by the platform that has it. */
public class MintSettingsLink(
    public val title: String,
    public val note: String?,
    public val tag: String,
    public val onClick: () -> Unit,
)

/** [links] as action rows under a section label, nothing when there are none. */
@Composable
public fun MintSettingsLinks(
    label: String,
    links: List<MintSettingsLink>,
) {
    if (links.isEmpty()) return
    MintSection(label)
    for (link in links) {
        MintActionRow(link.title, link.onClick, Modifier.testTag(link.tag), trailing = "\u2192", note = link.note)
    }
}
