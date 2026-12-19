package moe.boundless.kmp.ui.panel

import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The room a display cutout or a rail takes at the start and the end of a page, in layout direction. */
@Immutable
internal data class SideInsets(
    val start: Dp = 0.dp,
    val end: Dp = 0.dp,
) {
    /** Whether either side has room. */
    val any: Boolean get() = start > 0.dp || end > 0.dp

    /** Building them. */
    companion object {
        /** No room at either side. */
        val None = SideInsets()
    }
}

/**
 * Widens the box into the [sides] beside it, so a backdrop or a bar reaches the edge of the screen while the content, padded back in
 * by the same amounts, keeps clear of a cutout. The box keeps the size it was given, so nothing around it moves.
 */
internal fun Modifier.bleedSides(sides: SideInsets): Modifier =
    if (!sides.any) {
        this
    } else {
        layout { measurable, constraints ->
            val startPx = sides.start.roundToPx()
            val extra = startPx + sides.end.roundToPx()
            val placeable =
                measurable.measure(
                    constraints.copy(
                        minWidth = if (constraints.minWidth > 0) constraints.minWidth + extra else 0,
                        maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + extra else constraints.maxWidth,
                    ),
                )
            val width = if (constraints.hasBoundedWidth) constraints.maxWidth else placeable.width - extra
            layout(width, placeable.height) { placeable.placeRelative(-startPx, 0) }
        }
    }
