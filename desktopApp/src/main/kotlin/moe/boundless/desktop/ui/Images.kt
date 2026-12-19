package moe.boundless.desktop.ui

import androidx.compose.ui.Alignment
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import moe.boundless.core.images.ImageRef
import moe.boundless.desktop.images.DesktopImageLoader
import moe.boundless.kmp.ui.theme.panel
import moe.boundless.ui.app.LocalCoverPixels

/** The loader of the window's pictures. Null in a test that draws without one: every picture is then its placeholder. */
internal val LocalImageLoader = staticCompositionLocalOf<DesktopImageLoader?> { null }

private const val FALLBACK_SIDE_PX = 512
private const val MAX_SIDE_PX = 2048
private val BLUR_RADIUS = 28.dp

/**
 * A remote picture drawn into the box it is given, decoded to about the size of that box. Until it arrives, or when it cannot
 * be loaded, the box shows the card color. [blurred] hides a cover behind a blur, as the content rule asks.
 */
@Composable
internal fun RemoteImage(
    ref: ImageRef?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
    blurred: Boolean = false,
    surface: Boolean = true,
    alignment: Alignment = Alignment.Center,
) {
    val loader = LocalImageLoader.current
    BoxWithConstraints((if (surface) modifier.background(MaterialTheme.panel.surfaceSolid) else modifier).clipToBounds()) {
        val side = longestSide(constraints.maxWidth, constraints.maxHeight)
        val bitmap: ImageBitmap? by produceState<ImageBitmap?>(null, ref, side, loader) {
            value = if (ref != null && loader != null) loader.load(ref, side) else null
        }
        val report = LocalCoverPixels.current
        LaunchedEffect(bitmap, report) { bitmap?.let { report?.invoke(it) } }
        bitmap?.let { picture ->
            Image(
                bitmap = picture,
                contentDescription = contentDescription,
                contentScale = contentScale,
                alignment = alignment,
                modifier = Modifier.fillMaxSize().then(if (blurred) Modifier.blur(BLUR_RADIUS) else Modifier),
            )
        }
    }
}

// An unbounded side (a list that measures its child freely) counts as the fallback, and no side asks for more than 2048 pixels.
internal fun longestSide(
    maxWidth: Int,
    maxHeight: Int,
): Int {
    fun bounded(side: Int) = if (side == androidx.compose.ui.unit.Constraints.Infinity) FALLBACK_SIDE_PX else side.coerceAtMost(MAX_SIDE_PX)
    return maxOf(bounded(maxWidth), bounded(maxHeight)).coerceAtLeast(1)
}
