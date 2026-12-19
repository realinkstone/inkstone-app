package moe.boundless.kmp.series.page

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.ui.theme.panel
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Which side of a row a swipe pulls it from: the finger moving right uncovers the leading side, moving left the trailing one. */
internal enum class SwipeEdge { Leading, Trailing }

/**
 * The rules of a swipe on a chapter row (the Apple `ChapterSwipe`), in dp. The rows sit in a lazy list under a pinned heading, so
 * the page draws the swipe itself. The rules are pure, so a test reads them without a gesture.
 */
internal object ChapterSwipeRules {
    /** How far a finger goes before a drag counts as a swipe at all. */
    const val START_DISTANCE = 24f

    /** How many times wider than tall a drag must be to pull a row, so scrolling the list never drags rows by drifting. */
    const val SIDEWAYS_RATIO = 2.2f

    /** How far a release fires the action. */
    const val COMMIT_DISTANCE = 88f

    /** How far the row follows the finger at the most. */
    const val MAX_PULL = 120f

    /** What the row moves beyond the commit distance, as a share of the finger. */
    private const val OVERPULL = 0.25f

    /** Whether a drag is clearly sideways, not merely more sideways than up or down, so scrolling keeps every vertical and diagonal drag. */
    fun isSideways(
        width: Float,
        height: Float,
    ): Boolean = abs(width) >= START_DISTANCE && abs(width) >= abs(height) * SIDEWAYS_RATIO

    /**
     * The edge a drag pulls the row from. A pull to the right always has an action, one to the left only when the row has a trailing
     * one ([hasTrailing]).
     */
    fun edge(
        width: Float,
        height: Float,
        hasTrailing: Boolean,
    ): SwipeEdge? {
        if (!isSideways(width, height)) return null
        if (width > 0f) return SwipeEdge.Leading
        return if (hasTrailing) SwipeEdge.Trailing else null
    }

    /** How far the row has moved for a drag: with the finger up to the distance that fires, then slowly to the limit. Negative to the left. */
    fun pull(
        width: Float,
        height: Float,
        hasTrailing: Boolean,
    ): Float {
        val edge = edge(width, height, hasTrailing) ?: return 0f
        val distance = abs(width)
        val eased = if (distance <= COMMIT_DISTANCE) distance else COMMIT_DISTANCE + (distance - COMMIT_DISTANCE) * OVERPULL
        val limited = min(eased, MAX_PULL)
        return if (edge == SwipeEdge.Leading) limited else -limited
    }

    /** The edge whose action a release fires: the drag went far enough and was still sideways. */
    fun committed(
        width: Float,
        height: Float,
        hasTrailing: Boolean,
    ): SwipeEdge? {
        val edge = edge(width, height, hasTrailing) ?: return null
        return if (abs(width) >= COMMIT_DISTANCE) edge else null
    }

    /** Whether a pull has gone far enough that letting go would fire, so the strip behind the row can say so. */
    fun isArmed(pull: Float): Boolean = abs(pull) >= COMMIT_DISTANCE

    /** The action of a row's leading swipe: the read mark, which flips. */
    fun leading(isRead: Boolean): ChapterMenuAction = if (isRead) ChapterMenuAction.MarkUnread else ChapterMenuAction.MarkRead

    /** The action of a row's trailing swipe: Mark read up to here, or none for a chapter that cannot take it. */
    fun trailing(canMarkUpTo: Boolean): ChapterMenuAction? = if (canMarkUpTo) ChapterMenuAction.MarkUpTo else null
}

/** What a swipe strip is filled with and the ink on it. */
private class StripLook(
    val fill: Modifier,
    val ink: Color,
    val icon: ImageVector,
)

private val SlateFill = Color(0xFF78909C)
private val IndigoFill = Color(0xFF3F51B5)
private const val UNARMED_INK = 0.6f
private const val SETTLE_STIFFNESS = 700f

/**
 * Lets the reader drag a chapter row sideways to run its action: the read mark from the left, Mark read up to here from the right.
 * The row follows the finger and uncovers a strip with the action's name, which fires on release once the drag has gone far enough.
 * A vertical or diagonal drag is left to the list, and a tap or a long press to the row. The strip takes the row's [shape].
 * [label] is the words of an action. Only a row with [enabled] set can be swiped.
 */
@Composable
internal fun ChapterSwipe(
    leading: ChapterMenuAction,
    trailing: ChapterMenuAction?,
    label: (ChapterMenuAction) -> String,
    shape: Shape,
    enabled: Boolean,
    onAction: (ChapterMenuAction) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current.density
    val hasTrailing = trailing != null
    val run by rememberUpdatedState(onAction)
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    var pull by remember { mutableFloatStateOf(0f) }

    // The row goes back to rest when the drag ends, or when scrolling takes it over.
    LaunchedEffect(enabled) { if (!enabled) offset.snapTo(0f) }
    val swipe =
        if (!enabled) {
            Modifier
        } else {
            Modifier.pointerInput(hasTrailing, leading, trailing) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var total = Offset.Zero
                    var swiping = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed && !swiping) break
                        total += change.positionChange()
                        val width = total.x / density
                        val height = total.y / density
                        if (!swiping) {
                            if (ChapterSwipeRules.isSideways(width, height)) {
                                swiping = true
                            } else if (abs(height) >= ChapterSwipeRules.START_DISTANCE) {
                                // A vertical drag is the list's. This gesture is not a swipe, and nothing in it is taken.
                                break
                            }
                        }
                        if (swiping) {
                            change.consume()
                            pull = ChapterSwipeRules.pull(width, height, hasTrailing)
                            scope.launch { offset.snapTo(pull * density) }
                        }
                        if (!change.pressed) {
                            if (swiping) {
                                when (ChapterSwipeRules.committed(width, height, hasTrailing)) {
                                    SwipeEdge.Leading -> run(leading)
                                    SwipeEdge.Trailing -> trailing?.let(run)
                                    null -> Unit
                                }
                            }
                            break
                        }
                    }
                    pull = 0f
                    scope.launch { offset.animateTo(0f, spring(stiffness = SETTLE_STIFFNESS)) }
                }
            }
        }
    Box(modifier = modifier.then(swipe)) {
        val moved = offset.value
        if (moved != 0f) {
            val entry = if (moved > 0f) leading else trailing
            if (entry != null) Strip(entry, label(entry), moved / density, shape, Modifier.matchParentSize())
        }
        Box(modifier = Modifier.offset { IntOffset(offset.value.roundToInt(), 0) }) { content() }
    }
}

@Composable
private fun Strip(
    action: ChapterMenuAction,
    label: String,
    pullDp: Float,
    shape: Shape,
    modifier: Modifier,
) {
    val theme = MaterialTheme.panel
    val look = stripLook(action)
    val leading = pullDp > 0f
    Box(modifier = modifier, contentAlignment = if (leading) Alignment.CenterStart else Alignment.CenterEnd) {
        Row(
            modifier =
                Modifier
                    .fillMaxHeight()
                    .width(abs(pullDp).dp)
                    .clip(shape)
                    .then(look.fill)
                    .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, if (leading) Alignment.Start else Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val ink = look.ink.copy(alpha = if (ChapterSwipeRules.isArmed(pullDp)) 1f else UNARMED_INK)
            Icon(look.icon, contentDescription = null, tint = ink)
            Text(label, style = theme.typography.style(TextRole.RowSubtitle).copy(color = ink), maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun stripLook(action: ChapterMenuAction): StripLook {
    val theme = MaterialTheme.panel
    return when (action) {
        ChapterMenuAction.MarkRead -> StripLook(Modifier.background(theme.accent.brush), theme.accent.onAccent, Icons.Outlined.Check)
        ChapterMenuAction.MarkUnread -> StripLook(Modifier.background(SlateFill), Color.White, Icons.Outlined.Undo)
        else -> StripLook(Modifier.background(IndigoFill), Color.White, Icons.Outlined.DoneAll)
    }
}
