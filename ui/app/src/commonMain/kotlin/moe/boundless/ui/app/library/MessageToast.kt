package moe.boundless.ui.app.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import moe.boundless.core.common.UserMessage
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintMotion
import moe.boundless.ui.mint.MintType

/** How long a notice stays: an error a little longer than a plain note. */
internal object ToastRules {
    const val NOTICE_MS = 4_000L
    const val ERROR_MS = 7_000L

    fun durationOf(message: UserMessage): Long = if (message.isError) ERROR_MS else NOTICE_MS
}

/**
 * Shows [message] once at the foot of the screen, then calls [onShown] with its id, which the screen turns into its `MessageShown`
 * event. The effect is keyed on the id, so a recomposition does not show it twice. A notice cut short by the screen leaving or by a
 * newer message is not acknowledged: it stays in the state and is shown again, since the reader did not see it through. A solid
 * surface in a hairline frame, an error with the error colour on its edge; a screen reader hears it as a polite live region.
 */
@Composable
internal fun MessageToast(
    message: UserMessage?,
    onShown: (Long) -> Unit,
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    val currentOnShown by rememberUpdatedState(onShown)
    var visibleId by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(message?.id) {
        if (message == null) {
            visibleId = null
            return@LaunchedEffect
        }
        visibleId = message.id
        delay(ToastRules.durationOf(message))
        currentOnShown(message.id)
    }
    val shown = message != null && visibleId == message.id
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(if (animate) FADE_MS else 0, easing = MintMotion.Ease))
    if (message == null) return
    val fonts = LocalMintFonts.current
    val shape = RoundedCornerShape(4.dp)
    BasicText(
        message.text,
        modifier
            .widthIn(max = 520.dp)
            .graphicsLayer { this.alpha = alpha }
            .background(MintColors.Raised, shape)
            .border(MintMetrics.Hairline, if (message.isError) MintColors.Error else MintColors.Line, shape)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag(LibraryTags.MESSAGE),
        style = MintType.body(fonts).copy(color = MintColors.Bone, fontSize = 14.sp, lineHeight = 20.sp),
    )
}

private const val FADE_MS = 250
