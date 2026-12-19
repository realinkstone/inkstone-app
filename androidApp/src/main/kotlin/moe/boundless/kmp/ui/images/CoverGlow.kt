package moe.boundless.kmp.ui.images

import android.os.Build
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import moe.boundless.core.images.ImageRef

private const val GLOW_BLUR_DP = 28
private const val DEFAULT_STRENGTH = 0.3f

/**
 * A soft glow of a cover behind a list row: the picture blurred and dimmed, strongest at its leading edge and gone toward the other
 * side, so a row of a list picks up the colors of its title. A hidden cover glows from its own blurred stand in, so nothing of it
 * shows. Fill the row with it, behind the row's content. The blur needs Android 12; before it the row has no glow.
 */
@Composable
internal fun CoverGlow(
    ref: ImageRef?,
    blurred: Boolean,
    modifier: Modifier = Modifier,
    strength: Float = DEFAULT_STRENGTH,
) {
    if (ref == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    CoverImage(
        ref = ref,
        blurred = blurred,
        modifier =
            modifier
                .graphicsLayer {
                    alpha = strength
                    compositingStrategy = CompositingStrategy.Offscreen
                }.blur(GLOW_BLUR_DP.dp)
                .drawWithContent {
                    drawContent()
                    drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent)), blendMode = BlendMode.DstIn)
                },
    )
}
