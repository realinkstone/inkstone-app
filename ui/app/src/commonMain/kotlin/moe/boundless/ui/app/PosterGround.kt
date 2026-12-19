package moe.boundless.ui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import moe.boundless.core.images.ImageRef
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.PageEdge
import moe.boundless.ui.mint.fadeToPage

/** The numbers of a poster ground. */
internal object PosterRecipes {
    /** How much of the box the wash into the page colour covers along the top and the foot. */
    const val TOP_REACH = 0.1f
    const val FOOT_REACH = 0.66f
    const val FOOT_HOLD = 0.16f

    /** The band of the box the art shows clear in: below the wash at the top, above where the foot wash is half over it. */
    val CLEAR: ClosedFloatingPointRange<Float> = TOP_REACH..0.5f

    /** When the art keeps to the end side, the share of its own width the wash takes after its start edge, which the wash hides. */
    const val START_RAMP = 0.5f
}

/**
 * A cover laid across a page as its ground, for words set over it. It fills the width it is given edge to edge, cropped so the face
 * on it stays in view. With [artFraction] under 1 the art keeps to the end side and the start side is left to the words. The page
 * colour washes over its top and foot, and over its start side when the art keeps to one, so the words laid on it stay readable. A
 * cover the content settings hide stays hidden: [blurred] says so to the cover. A [still] is a landscape frame and not a poster.
 */
@Composable
internal fun PosterGround(
    ref: ImageRef?,
    blurred: Boolean,
    modifier: Modifier = Modifier,
    artFraction: Float = 1f,
    still: Boolean = false,
) {
    val cover = LocalCover.current
    val oneSided = artFraction < 1f
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds().background(MintColors.Page)) {
        // The crop is made for the box that shows, so the face lands in it.
        CoverStage(
            ref = ref,
            blurred = blurred,
            modifier = Modifier.align(if (oneSided) Alignment.TopEnd else Alignment.TopStart).fillMaxHeight().width(maxWidth * artFraction),
            glowOnly = still,
            clear = PosterRecipes.CLEAR,
        ) { cover(ref, blurred, it) }
        Box(Modifier.matchParentSize().fadeToPage(PageEdge.Top, reach = PosterRecipes.TOP_REACH, hold = 0f, strength = 1f))
        Box(
            Modifier
                .matchParentSize()
                .fadeToPage(PageEdge.Bottom, reach = PosterRecipes.FOOT_REACH, hold = PosterRecipes.FOOT_HOLD, strength = 1f),
        )
        if (oneSided) {
            Box(
                Modifier
                    .matchParentSize()
                    .fadeToPage(
                        PageEdge.Left,
                        reach = 1f - artFraction * (1f - PosterRecipes.START_RAMP),
                        hold = 1f - artFraction,
                        strength = 1f,
                    ),
            )
        }
    }
}
