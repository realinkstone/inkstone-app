package moe.boundless.desktop.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import moe.boundless.core.images.ImageRef
import moe.boundless.desktop.ui.RemoteImage
import moe.boundless.desktop.ui.interactive
import moe.boundless.kmp.ui.panel.PosterCaption
import moe.boundless.kmp.ui.panel.PosterCover
import moe.boundless.kmp.ui.theme.panel

private const val HOVER_SCALE = 1.025f
private const val LIFT_MILLIS = 120

/**
 * A title as a cover with its name under it, for any grid of titles (Browse, Search, History, the shelves). The pointer over it
 * lifts the cover a little and washes the tile, the hand cursor shows, a click opens it and a right click is [onSecondaryClick].
 * [overlay] is drawn over the cover for badges and a progress bar. A cover the content rules hide is blurred by [coverBlurred].
 */
@Composable
internal fun CoverTile(
    title: String,
    cover: ImageRef?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    meta: String? = null,
    coverBlurred: Boolean = false,
    selected: Boolean? = null,
    onSecondaryClick: (() -> Unit)? = null,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
) {
    val panel = MaterialTheme.panel
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val lift = animateFloatAsState(if (hovered) HOVER_SCALE else 1f, tween(LIFT_MILLIS), label = "coverLift")
    Column(
        modifier
            .hoverable(hover)
            .interactive(onClick, panel.shapes.tile, onSecondaryClick = onSecondaryClick)
            .padding(4.dp)
            .semantics(mergeDescendants = true) {
                if (selected != null) stateDescription = if (selected) "Selected" else "Not selected"
            },
    ) {
        PosterCover(
            Modifier.fillMaxWidth().graphicsLayer {
                scaleX = lift.value
                scaleY = lift.value
            },
            selected = selected == true,
            overlay = overlay,
        ) { RemoteImage(cover, Modifier.fillMaxSize(), title, blurred = coverBlurred) }
        PosterCaption(title, meta = meta)
    }
}
