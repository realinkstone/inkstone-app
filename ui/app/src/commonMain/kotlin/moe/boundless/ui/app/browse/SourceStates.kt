package moe.boundless.ui.app.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.ScreenError
import moe.boundless.feature.browse.BrowseAvailability
import moe.boundless.feature.browse.EmptyReason
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.browse_all_hidden_body
import moe.boundless.ui.app.resources.browse_all_hidden_title
import moe.boundless.ui.app.resources.browse_failed_title
import moe.boundless.ui.app.resources.browse_load_failed
import moe.boundless.ui.app.resources.browse_load_more
import moe.boundless.ui.app.resources.browse_no_results_body
import moe.boundless.ui.app.resources.browse_no_results_title
import moe.boundless.ui.app.resources.browse_retry
import moe.boundless.ui.app.resources.browse_unavailable_disabled
import moe.boundless.ui.app.resources.browse_unavailable_locked
import moe.boundless.ui.app.resources.browse_unavailable_not_installed
import moe.boundless.ui.app.resources.browse_verify
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.SweepStrip
import moe.boundless.ui.mint.mintCaps
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The least height of the words of a state, so they sit well down the page and do not hug the tabs. */
private const val STATE_MIN_HEIGHT_DP = 360
private const val STATE_WORDS_MAX_DP = 560

/** The words of the explanation for a source that cannot be browsed. A source that is ready or loading has none. */
internal fun BrowseAvailability.explanation(): StringResource =
    when (this) {
        BrowseAvailability.NotInstalled -> Res.string.browse_unavailable_not_installed
        BrowseAvailability.Disabled -> Res.string.browse_unavailable_disabled
        BrowseAvailability.Locked -> Res.string.browse_unavailable_locked
        BrowseAvailability.Loading, BrowseAvailability.Ready -> Res.string.browse_load_failed
    }

/** The wait for a page: a sweep along a hairline between the gutters. */
@Composable
internal fun LoadingStrip(
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    SweepStrip(animate, modifier.fillMaxWidth().padding(horizontal = MintMetrics.Gutter, vertical = 16.dp))
}

/**
 * The words of a state in a column down the page: a heavy headline, the line under it, and the action that answers it. One shape for
 * the three states of a source's page, so they read as one family.
 */
@Composable
internal fun StateColumn(
    headline: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    action: @Composable () -> Unit = {},
) {
    val fonts = LocalMintFonts.current
    Column(
        modifier.fillMaxWidth().heightIn(min = STATE_MIN_HEIGHT_DP.dp).padding(horizontal = MintMetrics.Gutter),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    ) {
        BasicText(
            headline.mintCaps(),
            Modifier.widthIn(max = STATE_WORDS_MAX_DP.dp).semantics { heading() },
            style = MintType.display(fonts).copy(fontSize = 30.sp, lineHeight = 34.sp),
            overflow = TextOverflow.Ellipsis,
            maxLines = 5,
        )
        if (note != null) BasicText(note, Modifier.widthIn(max = STATE_WORDS_MAX_DP.dp), style = MintType.body(fonts))
        action()
    }
}

/**
 * A source that is not installed, is switched off or is locked: the reason and nothing else. No request was sent, and there is nothing
 * to press, because a locked source cannot be unlocked from here and a disabled one is not listed in Browse.
 */
@Composable
internal fun SourceUnavailable(
    availability: BrowseAvailability,
    modifier: Modifier = Modifier,
) {
    StateColumn(stringResource(availability.explanation()), modifier.testTag(BrowseTags.UNAVAILABLE))
}

/**
 * The first page failed and nothing is shown: the headline, the words the source gave, and Retry. A security check shows Verify in
 * Browser instead where the host can open the site's browser ([onVerify]); once the check clears the page asks again.
 */
@Composable
internal fun SourceFailed(
    error: ScreenError,
    onRetry: () -> Unit,
    onVerify: (suspend (String) -> Boolean)?,
    modifier: Modifier = Modifier,
) {
    val origin = error.challengeOrigin?.takeIf { error.kind == ErrorKind.Challenge }
    val verify = if (origin != null) onVerify else null
    val scope = rememberCoroutineScope()
    var verifying by remember { mutableStateOf(false) }
    StateColumn(
        headline = stringResource(Res.string.browse_failed_title),
        modifier = modifier.testTag(BrowseTags.FAILED),
        note = error.message.ifBlank { stringResource(Res.string.browse_load_failed) },
    ) {
        if (verify != null && origin != null) {
            MintButton(
                text = stringResource(Res.string.browse_verify),
                onClick = {
                    if (!verifying) {
                        verifying = true
                        scope.launch {
                            val cleared = verify(origin)
                            verifying = false
                            if (cleared) onRetry()
                        }
                    }
                },
                modifier = Modifier.testTag(BrowseTags.FAILED_ACTION),
            )
        } else {
            MintButton(stringResource(Res.string.browse_retry), onRetry, Modifier.testTag(BrowseTags.FAILED_ACTION))
        }
    }
}

/**
 * The grid has no title to show: the source answered nothing, or the content settings hide everything it sent so far. The second
 * offers to load more, since the next page may hold titles that are shown.
 */
@Composable
internal fun SourceEmpty(
    reason: EmptyReason,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (reason) {
        EmptyReason.NoResults -> {
            StateColumn(
                headline = stringResource(Res.string.browse_no_results_title),
                modifier = modifier.testTag(BrowseTags.EMPTY),
                note = stringResource(Res.string.browse_no_results_body),
            )
        }

        EmptyReason.AllHidden -> {
            StateColumn(
                headline = stringResource(Res.string.browse_all_hidden_title),
                modifier = modifier.testTag(BrowseTags.EMPTY),
                note = stringResource(Res.string.browse_all_hidden_body),
            ) {
                MintButton(stringResource(Res.string.browse_load_more), onContinue, Modifier.testTag(BrowseTags.EMPTY_ACTION))
            }
        }
    }
}
