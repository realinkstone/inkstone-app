package moe.boundless.ui.app.search

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.search_cancel
import moe.boundless.ui.app.resources.search_retry
import moe.boundless.ui.mint.Entrances
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintProgressBar
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.SweepStrip
import moe.boundless.ui.mint.fadeUp
import moe.boundless.ui.mint.mintCaps
import moe.boundless.ui.mint.rememberEntrances
import org.jetbrains.compose.resources.stringResource

private val TextWidth = 560.dp
private val NoticeBarWidth = 64.dp

/**
 * A full screen state: a heavy headline, the note under it and the button [StateRules] gives it. [onButton] gets the kind of the
 * button that was pressed.
 */
@Composable
internal fun MessageState(
    spec: StateSpec,
    onButton: (ButtonKind) -> Unit,
    modifier: Modifier = Modifier,
    entrances: Entrances = rememberEntrances(),
    animate: Boolean = false,
) {
    val fonts = LocalMintFonts.current
    val title = spec.title.text()
    val body = spec.body?.text()
    val button = spec.button
    val buttonLabel = button?.label?.text()
    Column(
        modifier
            .fillMaxSize()
            .padding(horizontal = MintMetrics.Gutter)
            .testTag(SearchTags.STATE),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    ) {
        BasicText(
            title.mintCaps(),
            Modifier.widthIn(max = TextWidth).fadeUp(entrances, "title:$title", 0, animate).semantics { heading() },
            style = MintType.display(fonts).copy(fontSize = 44.sp),
            overflow = TextOverflow.Ellipsis,
            maxLines = 5,
        )
        if (body != null) {
            BasicText(body, Modifier.widthIn(max = TextWidth).fadeUp(entrances, "body:$title", 1, animate), style = MintType.body(fonts))
        }
        if (button != null && buttonLabel != null) {
            MintButton(
                buttonLabel,
                { onButton(button.kind) },
                Modifier.testTag(SearchTags.STATE_ACTION).fadeUp(entrances, "action:$title", 2, animate),
            )
        }
    }
}

/** The tab with nothing searched yet: an invitation to type, naming the sources. */
@Composable
internal fun InvitationState(
    spec: StateSpec,
    modifier: Modifier = Modifier,
    entrances: Entrances = rememberEntrances(),
    animate: Boolean = false,
) {
    val fonts = LocalMintFonts.current
    val title = spec.title.text()
    val body = spec.body?.text()
    Column(
        modifier
            .fillMaxSize()
            .padding(horizontal = MintMetrics.Gutter)
            .testTag(SearchTags.STATE),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    ) {
        BasicText(
            title.mintCaps(),
            Modifier.widthIn(max = TextWidth).fadeUp(entrances, "title:$title", 0, animate).semantics { heading() },
            style = MintType.display(fonts).copy(fontSize = 44.sp),
            overflow = TextOverflow.Ellipsis,
            maxLines = 5,
        )
        if (body != null) {
            BasicText(body, Modifier.widthIn(max = TextWidth).fadeUp(entrances, "body:$title", 1, animate), style = MintType.body(fonts))
        }
    }
}

/**
 * The wait before any source has answered: a sweep along a hairline and "Searching A, B…", naming the sources that are out, with
 * Cancel, which clears the field and so drops the search.
 */
@Composable
internal fun SearchingState(
    label: String,
    animate: Boolean,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fonts = LocalMintFonts.current
    Column(
        modifier
            .fillMaxSize()
            .padding(horizontal = MintMetrics.Gutter)
            .testTag(SearchTags.SEARCHING),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SweepStrip(animate, Modifier.width(160.dp))
        BasicText(
            label,
            Modifier.widthIn(max = TextWidth).semantics { liveRegion = LiveRegionMode.Polite },
            style = MintType.body(fonts).copy(textAlign = TextAlign.Center),
        )
        MintTextAction(
            stringResource(Res.string.search_cancel),
            onCancel,
            Modifier.testTag(SearchTags.SEARCHING_CANCEL),
            tone = MintTone.Dim,
        )
    }
}

/** The line above results that have come while other sources are still out: a bar that fills as they answer, and "Searching 3 of 9". */
@Composable
internal fun StillSearchingNotice(
    label: String,
    fraction: Float,
    modifier: Modifier = Modifier,
) {
    val fonts = LocalMintFonts.current
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), label = "search_progress")
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = MintMetrics.Gutter, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MintProgressBar(shown, Modifier.width(NoticeBarWidth))
        BasicText(
            label,
            Modifier.testTag(SearchTags.NOTICE_PENDING).semantics { liveRegion = LiveRegionMode.Polite },
            style = MintType.body(fonts).copy(color = MintColors.Dim, fontSize = 12.5.sp),
        )
    }
}

/** The line above the results when some sources failed and the rest answered, with a way to ask them again. */
@Composable
internal fun FailureNotice(
    label: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fonts = LocalMintFonts.current
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter - 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            label,
            Modifier.weight(1f).testTag(SearchTags.NOTICE_FAILED),
            style = MintType.body(fonts).copy(color = MintColors.Dim, fontSize = 12.5.sp),
        )
        MintTextAction(stringResource(Res.string.search_retry), onRetry, Modifier.testTag(SearchTags.NOTICE_RETRY))
    }
}
