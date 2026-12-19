package moe.boundless.desktop.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.core.common.UserMessage
import moe.boundless.desktop.ui.AppSpinner
import moe.boundless.desktop.ui.EmptyBlock
import moe.boundless.desktop.ui.LocalNotices

/** How wide the column of a settings style page grows before it stops: a long line of glass is harder to read than a short one. */
internal val PAGE_MAX_WIDTH = 760.dp

/** Lays [content] out as a column of at most [maxWidth], centered in the room the page has. */
@Composable
internal fun CenteredColumn(
    modifier: Modifier = Modifier,
    maxWidth: Dp = PAGE_MAX_WIDTH,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = maxWidth).fillMaxWidth().fillMaxSize()) { content() }
    }
}

/** The spinner in the middle of the room a page has, while its first read runs. */
@Composable
internal fun LoadingBlock(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { AppSpinner() }
}

/** A failure with the one way out: ask again. */
@Composable
internal fun FailureBlock(
    message: String,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        EmptyBlock(
            Icons.Outlined.ErrorOutline,
            "Something went wrong",
            message,
            actionLabel = if (onRetry != null) "Try again" else null,
            onAction = onRetry,
        )
    }
}

/**
 * Shows the [message] of a state holder once as a notice and tells the holder it was shown. The id, not the text, is what a new
 * message is told by, so the same sentence twice in a row shows twice.
 */
@Composable
internal fun MessageEffect(
    message: UserMessage?,
    onShown: (Long) -> Unit,
) {
    val notices = LocalNotices.current
    val shown by rememberUpdatedState(onShown)
    LaunchedEffect(message?.id) {
        val current = message ?: return@LaunchedEffect
        notices(current.text)
        shown(current.id)
    }
}
