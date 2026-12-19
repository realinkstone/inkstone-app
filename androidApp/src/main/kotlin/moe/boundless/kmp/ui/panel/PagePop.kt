package moe.boundless.kmp.ui.panel

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import moe.boundless.kmp.navigation.rememberReduceMotion

private const val FROM_SCALE = 0.93f
private const val RISE_DP = 26f
private const val FADE_MS = 160

/**
 * The first showing of a page's content: it rises from the top bar a little small and springs up past its size and back, so a page
 * that was waiting on its stores arrives as one thing and does not appear in pieces. It plays once for each time the page is opened
 * (the saved flag outlives the composition a covered page loses), and holds still under Reduce Motion.
 */
@Composable
internal fun Modifier.popIn(): Modifier {
    val reduce = rememberReduceMotion()
    var played by rememberSaveable { mutableStateOf(false) }
    val play = remember { !reduce && !played }
    val scale = remember { Animatable(if (play) FROM_SCALE else 1f) }
    val alpha = remember { Animatable(if (play) 0f else 1f) }
    LaunchedEffect(Unit) {
        played = true
        if (play) {
            launch { alpha.animateTo(1f, tween(FADE_MS)) }
            scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow))
        }
    }
    return graphicsLayer {
        val s = scale.value
        if (s != 1f || alpha.value != 1f) {
            scaleX = s
            scaleY = s
            this.alpha = alpha.value
            // The spring overshoots, so the rise overshoots with it: the content settles a hair above its place and back.
            translationY = (1f - (s - FROM_SCALE) / (1f - FROM_SCALE)) * RISE_DP * density
            transformOrigin = TransformOrigin(0.5f, 0f)
        }
    }
}
