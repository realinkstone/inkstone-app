package moe.boundless.kmp.sources

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.components.AppSpinner

private const val SHOW_AFTER_MS = 220L
private const val FADE_MS = 200

/**
 * A spinner in the middle of whatever space it is given, for a screen that has nothing to show yet. It waits a beat and fades in, so a
 * screen that is ready in a few frames never flashes a spinner before its content.
 */
@Composable
internal fun LoadingBox(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.common_loading)
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(SHOW_AFTER_MS)
        alpha.animateTo(1f, tween(FADE_MS))
    }
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AppSpinner(modifier = Modifier.graphicsLayer { this.alpha = alpha.value }.semantics { contentDescription = label })
    }
}
