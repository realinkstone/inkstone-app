package moe.boundless.desktop.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity

/**
 * Where the content of a scrolling area stands, learned from the scrolling that passes by, so a list, a column and a grid are all
 * watched the same way and none has to hand over its state. [offset] is how far the content has gone up under the top edge, and
 * [atEnd] says the content has met its bottom. A scroll that cannot go further up means the top, and the count starts again from
 * zero, so a jump the list made by itself never leaves the count wrong for long.
 *
 * It only watches: a pushed page uses it to fold its large title into the toolbar. It draws nothing over the content, so no control
 * of a page is ever faded or blurred by it. The soft edges belong to the scrolling containers themselves (see `listEdgeFade`).
 */
@Stable
internal class ScrollEdges {
    private val travelled = mutableFloatStateOf(0f)
    private val end = mutableStateOf(false)

    /** The pixels the content has scrolled up under the top edge, never below zero. */
    val offset: Float get() = travelled.floatValue

    /** True once a scroll down found nothing more to show. */
    val atEnd: Boolean get() = end.value

    /** Watches the scrolling of whatever sits under the modifier this is given to. */
    val connection =
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                note(consumed.y, available.y)
                return Offset.Zero
            }

            override suspend fun onPostFling(
                consumed: Velocity,
                available: Velocity,
            ): Velocity = Velocity.Zero
        }

    /** Takes one scroll step: [consumed] moved the content, and [left] is what it could not use. Positive is toward the top. */
    internal fun note(
        consumed: Float,
        left: Float,
    ) {
        if (consumed != 0f) {
            travelled.floatValue = (travelled.floatValue - consumed).coerceAtLeast(0f)
            // Content moved up (a negative step) leaves the end; moving down it away from the end.
            end.value = false
        }
        if (left > 0f) travelled.floatValue = 0f
        if (left < 0f) end.value = true
    }

    /** Forgets what was learned, for a page whose content was replaced. */
    fun reset() {
        travelled.floatValue = 0f
        end.value = false
    }
}

@Composable
internal fun rememberScrollEdges(): ScrollEdges = remember { ScrollEdges() }

/** How strong the fade under the top edge is for a content that has scrolled [offsetPx] under it: none at the top, full at [fadePx]. */
internal fun topFadeStrength(
    offsetPx: Float,
    fadePx: Float,
): Float = if (fadePx <= 0f) 0f else (offsetPx / fadePx).coerceIn(0f, 1f)
