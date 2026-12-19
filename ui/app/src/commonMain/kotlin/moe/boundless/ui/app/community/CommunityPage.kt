package moe.boundless.ui.app.community

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.back
import moe.boundless.ui.app.wide.WIDE_ROW_MAX_DP
import moe.boundless.ui.mint.FittedHeadline
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintDesktop
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MINT_DESKTOP_WIDE_DP
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintTopBar
import moe.boundless.ui.mint.MintType
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

private const val CONTENT_MAX_DP = 720
private const val TITLE_PANE_SHARE = 0.28f
private const val TITLE_PANE_MIN_DP = 260
private const val TITLE_PANE_MAX_DP = 440

/**
 * A Community page in Mint: the top bar with [actions], the headline, the scrolling [content] and a toast for [notice]. Like
 * MintSettingsPage, with a slot for the bar's actions and the toast the friend pages answer in.
 */
@Composable
internal fun CommunityPage(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
    notice: String? = null,
    noticeIsError: Boolean = false,
    onNoticeShown: () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val direction = LocalLayoutDirection.current
    val key = remember(notice) { Clock.System.now().toEpochMilliseconds() }
    val desktop = LocalMintDesktop.current
    BoxWithConstraints(modifier.fillMaxSize().background(MintColors.Page), contentAlignment = Alignment.TopCenter) {
        val wide = desktop && maxWidth >= MINT_DESKTOP_WIDE_DP.dp
        val pane = (maxWidth * TITLE_PANE_SHARE).coerceIn(TITLE_PANE_MIN_DP.dp, TITLE_PANE_MAX_DP.dp)
        Column(
            Modifier
                .then(if (wide) Modifier else Modifier.widthIn(max = CONTENT_MAX_DP.dp))
                .fillMaxSize()
                .padding(
                    start = contentPadding.calculateStartPadding(direction),
                    end = contentPadding.calculateEndPadding(direction),
                    top = contentPadding.calculateTopPadding(),
                ),
        ) {
            MintTopBar("", onBack = onBack, backLabel = stringResource(Res.string.back), actions = actions)
            if (wide) {
                // The title in a pane of its own, the rows beside it, as the settings pages do.
                Row(Modifier.fillMaxSize().padding(horizontal = 48.dp)) {
                    FittedHeadline(title, Modifier.width(pane).padding(top = 8.dp), largest = 72.sp, animate = animate)
                    Spacer(Modifier.width(64.dp))
                    Column(
                        Modifier
                            .weight(1f)
                            .widthIn(max = WIDE_ROW_MAX_DP.dp)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        content()
                        Spacer(Modifier.height(contentPadding.calculateBottomPadding() + CommunityBottom))
                    }
                }
            } else {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = MintMetrics.Gutter)) {
                    FittedHeadline(title, Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp), largest = 56.sp, animate = animate)
                    content()
                    Spacer(Modifier.height(contentPadding.calculateBottomPadding() + CommunityBottom))
                }
            }
        }
        MintToast(
            if (notice == null) null else key,
            notice,
            onNoticeShown,
            Modifier.align(Alignment.BottomCenter).padding(bottom = contentPadding.calculateBottomPadding()),
            isError = noticeIsError,
        )
    }
}

/** One row of a Community list: a leading mark, the title over a dim line, and a trailing slot. A tap opens it when [onClick] is set. */
@Composable
internal fun CommunityRow(
    title: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    titleContent: (@Composable () -> Unit)? = null,
) {
    val fonts = LocalMintFonts.current
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 56.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (titleContent != null) {
                titleContent()
            } else {
                BasicText(
                    title,
                    style = MintType.title(fonts).copy(color = MintColors.Bone),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (note != null) BasicText(note, style = mintNote(fonts), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke(this)
    }
}

/** The rows of a list with a hairline between each. */
@Composable
internal fun <T> CommunityRows(
    items: List<T>,
    modifier: Modifier = Modifier,
    row: @Composable (Int, T) -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        items.forEachIndexed { index, item ->
            if (index > 0) Hairline()
            row(index, item)
        }
    }
}

/** Space the top of a block of the page. */
internal fun Modifier.blockTop(top: Dp = 14.dp): Modifier = padding(top = top)
