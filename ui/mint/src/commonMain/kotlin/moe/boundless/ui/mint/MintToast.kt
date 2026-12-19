package moe.boundless.ui.mint

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * A one-line notice that rises from the bottom, stays about three seconds and goes: the Mint stand-in for a snackbar. [key] tells two
 * notices with the same words apart; [onShown] runs once it has gone (or was tapped away), so the screen can clear it.
 */
@Composable
public fun MintToast(
    key: Long?,
    text: String?,
    onShown: () -> Unit,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
) {
    val shown by rememberUpdatedState(onShown)
    var last by remember { mutableStateOf(text.orEmpty()) }
    if (text != null) last = text
    LaunchedEffect(key) {
        if (key != null) {
            delay(SHOW_MS)
            shown()
        }
    }
    AnimatedVisibility(
        visible = key != null && text != null,
        modifier = modifier,
        enter = fadeIn(tween(MintMotion.PRESS_MS)) + slideInVertically(tween(MintMotion.PRESS_MS)) { it / 2 },
        exit = fadeOut(tween(MintMotion.PRESS_MS)) + slideOutVertically(tween(MintMotion.PRESS_MS)) { it / 2 },
    ) {
        val shape = RoundedCornerShape(4.dp)
        Row(
            Modifier
                .padding(horizontal = MintMetrics.Gutter, vertical = 16.dp)
                .widthIn(max = 560.dp)
                .background(MintColors.Page, shape)
                .border(MintMetrics.Hairline, if (isError) MintColors.Error else MintColors.Line, shape)
                .clickable { shown() }
                .semantics { liveRegion = LiveRegionMode.Polite }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(last, style = MintType.body(LocalMintFonts.current).copy(color = MintColors.Bone), maxLines = 3)
        }
    }
}

private const val SHOW_MS = 3_200L
