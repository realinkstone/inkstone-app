package moe.boundless.kmp.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.ScreenError
import moe.boundless.feature.settings.network.security.SiteVerifier
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.PreviewLooks
import org.koin.compose.koinInject

/**
 * A failure over a whole screen or an area, in the error recipe of design 7.1: a muted picture for its kind, an optional [title],
 * the message as the error wrote it (it is safe to show as written) and Retry as a secondary text button. A security check shows
 * Verify in Browser instead, which opens the site's browser and tries again once the check clears.
 */
@Composable
internal fun ErrorState(
    error: ScreenError,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
) {
    val retry = stringResource(R.string.common_retry)
    val verifyLabel = stringResource(R.string.common_verify_check)
    val origin = error.challengeOrigin?.takeIf { error.kind == ErrorKind.Challenge }
    val verifier = if (origin != null) koinInject<SiteVerifier>() else null
    val scope = rememberCoroutineScope()
    var verifying by remember { mutableStateOf(false) }
    // A security check is finished in the site's own browser; once it clears the screen tries again.
    val action =
        remember(retry, verifyLabel, onRetry, origin, verifying) {
            if (origin != null && verifier != null) {
                StateAction(verifyLabel) {
                    if (!verifying) {
                        verifying = true
                        scope.launch {
                            val cleared = verifier.verify(origin)
                            verifying = false
                            if (cleared) onRetry()
                        }
                    }
                }
            } else {
                StateAction(retry, onRetry)
            }
        }
    StateLayout(
        icon = error.kind.icon(),
        title = title,
        body = error.message,
        action = action,
        actionTag = CommonTags.ERROR_RETRY,
        modifier = modifier.tag(CommonTags.ERROR_STATE),
        kind = StateKind.Error,
    )
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun ErrorStatePreview() =
    PreviewLooks {
        ErrorState(
            error = ScreenError("Could not reach the server. Check your connection and try again.", ErrorKind.Network),
            onRetry = {},
            title = "Could not load",
            modifier = Modifier.fillMaxWidth().height(320.dp),
        )
    }
