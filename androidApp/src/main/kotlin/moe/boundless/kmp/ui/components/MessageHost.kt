package moe.boundless.kmp.ui.components

import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import moe.boundless.core.common.UserMessage
import moe.boundless.kmp.navigation.LocalNoticeLift
import moe.boundless.kmp.ui.BoundlessTheme

/** How a [UserMessage] looks as a snackbar: an error stays longer and can be dismissed, a notice goes by itself. */
@Immutable
internal class MessageVisuals(
    source: UserMessage,
) : SnackbarVisuals {
    val isError: Boolean = source.isError
    override val message: String = source.text
    override val actionLabel: String? = null
    override val withDismissAction: Boolean = source.isError
    override val duration: SnackbarDuration = if (source.isError) SnackbarDuration.Long else SnackbarDuration.Short
}

/**
 * Shows [message] in a snackbar once and then calls [onShown] with its id, which the screen turns into its `MessageShown`
 * event. The effect is keyed on the id, so a recomposition does not show it twice. A snackbar that is cut short by the
 * screen leaving or by a newer message is not acknowledged: the message stays in the state and is shown again, since the
 * reader did not see it through. Place this where a `Scaffold` takes its `snackbarHost`. Over a tab it rides above the floating bar.
 */
@Composable
internal fun MessageHost(
    message: UserMessage?,
    onShown: (Long) -> Unit,
    modifier: Modifier = Modifier,
    hostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    val currentOnShown by rememberUpdatedState(onShown)
    LaunchedEffect(message?.id) {
        if (message != null) showMessageOnce(message, hostState, currentOnShown)
    }
    val noticeLift = LocalNoticeLift.current
    SnackbarHost(
        hostState = hostState,
        modifier = modifier.offset { IntOffset(0, -noticeLift().roundToPx()) },
    ) { data -> MessageSnackbar(data) }
}

/** Suspends while [message] is on screen, then acknowledges it. Cancellation passes through before the acknowledgement. */
internal suspend fun showMessageOnce(
    message: UserMessage,
    host: SnackbarHostState,
    onShown: (Long) -> Unit,
) {
    host.showSnackbar(MessageVisuals(message))
    onShown(message.id)
}

@Composable
private fun MessageSnackbar(data: SnackbarData) {
    val isError = (data.visuals as? MessageVisuals)?.isError == true
    if (isError) {
        Snackbar(
            snackbarData = data,
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
            dismissActionContentColor = MaterialTheme.colorScheme.onErrorContainer,
        )
    } else {
        Snackbar(snackbarData = data)
    }
}

@Preview(showBackground = true)
@Composable
private fun MessageSnackbarPreview() {
    BoundlessTheme {
        MessageSnackbar(PreviewSnackbarData(MessageVisuals(UserMessage(id = 1, text = "Could not install Foo.", isError = true))))
    }
}

private class PreviewSnackbarData(
    override val visuals: SnackbarVisuals,
) : SnackbarData {
    override fun performAction() = Unit

    override fun dismiss() = Unit
}
