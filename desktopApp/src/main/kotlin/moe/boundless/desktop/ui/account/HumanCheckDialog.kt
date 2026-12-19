package moe.boundless.desktop.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.platform.ChromiumHumanCheck
import moe.boundless.desktop.platform.HumanCheck
import moe.boundless.desktop.platform.HumanCheckFailure
import moe.boundless.desktop.platform.HumanCheckRequest
import moe.boundless.desktop.platform.HumanCheckResult
import moe.boundless.desktop.ui.AccentButton
import moe.boundless.desktop.ui.AppSpinner
import moe.boundless.desktop.ui.LocalDesktopPaths
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.TextAction
import moe.boundless.desktop.ui.common.DialogActions
import moe.boundless.desktop.ui.common.DialogHost
import moe.boundless.desktop.ui.common.DialogNote
import moe.boundless.desktop.ui.common.DialogTitle
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.kmp.ui.theme.panel
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone

/** Shows the human check. The app uses a window of Edge or Chrome; a test puts a double in its place. */
internal val LocalHumanCheck = staticCompositionLocalOf<HumanCheck?> { null }

/** Test tags of the check dialog. */
internal object CheckTags {
    const val DIALOG = "check_dialog"
    const val RETRY = "check_retry"
}

/** The sentence for a check that could not be shown or finished. */
internal fun HumanCheckResult.sentence(): String? =
    when (this) {
        is HumanCheckResult.Passed -> {
            null
        }

        HumanCheckResult.Closed -> {
            AccountText.CHECK_CLOSED
        }

        is HumanCheckResult.Failed -> {
            when (reason) {
                HumanCheckFailure.NoBrowser -> AccountText.CHECK_NO_BROWSER
                HumanCheckFailure.BrowserDidNotStart -> AccountText.CHECK_NOT_STARTED
                HumanCheckFailure.Offline -> AccountText.CHECK_OFFLINE
                HumanCheckFailure.WidgetFailed -> AccountText.CHECK_WIDGET
                HumanCheckFailure.TimedOut -> AccountText.CHECK_TIMED_OUT
            }
        }
    }

@Composable
private fun rememberBrowserCheck(): HumanCheck {
    val scratch = LocalDesktopPaths.current.cacheDirectory.resolve("human-check")
    return remember(scratch) { ChromiumHumanCheck(scratch) }
}

/**
 * The question over the page while the check is open in the browser: what to do there, and Cancel. A token is good for one sign in,
 * so each press of the button asks for a fresh check and a spent token never reaches the next attempt. When the check cannot be
 * shown or is closed, the dialog says why and offers to try again. Leaving the dialog closes the browser window.
 */
@Composable
internal fun HumanCheckDialog(
    onPassed: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val check = LocalHumanCheck.current ?: rememberBrowserCheck()
    val dark = true
    var attempt by remember { mutableIntStateOf(0) }
    var ended by remember { mutableStateOf<HumanCheckResult?>(null) }
    val passed by rememberUpdatedState(onPassed)

    LaunchedEffect(attempt, check) {
        ended = null
        when (val result = check.solve(HumanCheckRequest(dark))) {
            is HumanCheckResult.Passed -> passed(result.token)
            else -> ended = result
        }
    }

    val problem = ended?.sentence()
    MintHost {
        MintDialog(
            AccountText.CHECK_TITLE,
            onDismiss,
            Modifier.testTag(CheckTags.DIALOG),
            message = problem ?: AccountText.CHECK_WAITING,
            animate = !LocalReduceMotion.current,
            content = {
                if (problem ==
                    null
                ) {
                    Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                }
            },
        ) {
            if (problem == null) {
                MintTextAction(AccountText.CHECK_CANCEL, onDismiss, tone = MintTone.Dim)
            } else {
                MintTextAction(AccountText.CHECK_CLOSE, onDismiss, tone = MintTone.Dim)
                MintTextAction(AccountText.CHECK_TRY_AGAIN, { attempt++ }, Modifier.testTag(CheckTags.RETRY), tone = MintTone.Accent)
            }
        }
    }
}
