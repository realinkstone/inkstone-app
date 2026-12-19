package moe.boundless.kmp.reader.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.reader.ChapterPullState
import moe.boundless.core.model.reader.PullDirection
import moe.boundless.core.model.reader.PullOrb
import moe.boundless.core.model.reader.PullToChange
import moe.boundless.kmp.ui.theme.panel

/** The way the finger moves during a pull: toward the middle from the edge it comes from. [degrees] turns an up arrow into it. */
internal enum class PullArrow(
    val degrees: Float,
) {
    Up(0f),
    Right(90f),
    Down(180f),
    Left(270f),
}

/** The screen edge a pull comes from. */
internal enum class PullEdge {
    Top,
    Bottom,
    Left,
    Right,
}

/** Where the hint sits and which way its arrow points, for a vertical or a horizontal view. Pure, so a test pins every case. */
internal object PullHintPlacement {
    /**
     * The edge of the pull. [vertical] is true for a strip and a vertical page view. [reverse] is true when the far end of a
     * horizontal view is drawn on the start side, as a right to left page view does.
     */
    fun edge(
        direction: PullDirection,
        vertical: Boolean,
        reverse: Boolean,
    ): PullEdge {
        val forward = direction == PullDirection.Next
        return when {
            vertical -> if (forward) PullEdge.Bottom else PullEdge.Top
            forward != reverse -> PullEdge.Right
            else -> PullEdge.Left
        }
    }

    /** The arrow of the pull: the finger moves up for the next chapter of a strip and back from the right edge of a page view. */
    fun arrow(
        direction: PullDirection,
        vertical: Boolean,
        reverse: Boolean,
    ): PullArrow =
        when (edge(direction, vertical, reverse)) {
            PullEdge.Bottom -> PullArrow.Up
            PullEdge.Top -> PullArrow.Down
            PullEdge.Right -> PullArrow.Left
            PullEdge.Left -> PullArrow.Right
        }
}

/**
 * The orb that tracks a pull toward a neighbour chapter: a glass circle at the edge the finger comes from that grows into a pill as
 * the pull goes on, a ring that fills around its arrow, the chapter's name coming into view, and, once letting go would open the
 * chapter, a pop with a check and a glow. The geometry and the words are the shared [PullOrb] and [PullToChange]. It never takes a
 * touch, and a screen reader hears the text as a live region.
 */
@Composable
internal fun ChapterPullHint(
    state: ChapterPullState,
    arrow: PullArrow,
    edge: PullEdge,
    chapterLabel: String?,
    colors: ReaderChromeColors,
    modifier: Modifier = Modifier,
) {
    val progress = state.progress.coerceIn(0.0, 1.0)
    val accent = MaterialTheme.panel.accentInk
    val text = PullToChange.text(state, chapterLabel)
    val ringFirst = edge != PullEdge.Right
    val pop by animateFloatAsState(
        targetValue = if (state.armed) ARMED_SCALE else 1f,
        animationSpec = spring(dampingRatio = POP_DAMPING, stiffness = Spring.StiffnessMedium),
        label = "pullOrbPop",
    )
    val shape = CircleShape
    val fillBrush =
        Brush.horizontalGradient(
            if (ringFirst) {
                listOf(
                    accent.copy(alpha = 0.36f),
                    accent.copy(alpha = 0.08f),
                )
            } else {
                listOf(accent.copy(alpha = 0.08f), accent.copy(alpha = 0.36f))
            },
        )
    Box(
        modifier =
            modifier
                .readerTag(ReaderTags.PULL_HINT)
                .clearAndSetSemantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = text
                }.graphicsLayer {
                    scaleX = pop
                    scaleY = pop
                }.shadow(if (state.armed) GLOW else (6 + 8 * progress).toFloat().dp, shape, ambientColor = accent, spotColor = accent)
                .width(PullOrb.width(progress).dp)
                .height(PullOrb.HEIGHT.dp)
                .clip(shape)
                .background(colors.surface, shape)
                .drawBehind {
                    val reach = size.width * (if (state.armed) 1.0 else progress).toFloat()
                    val left = if (ringFirst) 0f else size.width - reach
                    drawRect(fillBrush, topLeft = Offset(left, 0f), size = Size(reach, size.height))
                }.border(if (state.armed) 1.5.dp else 1.dp, if (state.armed) accent else colors.outline, shape)
                .padding(horizontal = 9.dp),
        contentAlignment = if (ringFirst) Alignment.CenterStart else Alignment.CenterEnd,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (ringFirst) {
                Ring(state, arrow, progress, accent, colors)
                Labels(state, chapterLabel, progress, colors, end = false, modifier = Modifier.weight(1f, fill = false))
            } else {
                Labels(state, chapterLabel, progress, colors, end = true, modifier = Modifier.weight(1f, fill = false))
                Ring(state, arrow, progress, accent, colors)
            }
        }
    }
}

// The arrow in a ring that fills with the pull; a check once armed.
@Composable
private fun Ring(
    state: ChapterPullState,
    arrow: PullArrow,
    progress: Double,
    accent: Color,
    colors: ReaderChromeColors,
) {
    val track = colors.onSurface.copy(alpha = 0.14f)
    val sweep = (if (state.armed) 1.0 else progress).toFloat() * FULL_TURN
    Box(Modifier.size(RING_SIZE), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = RING_STROKE.toPx()
            val inset = stroke / 2
            val arc = Size(size.width - stroke, size.height - stroke)
            drawArc(track, 0f, FULL_TURN, false, Offset(inset, inset), arc, style = Stroke(stroke))
            drawArc(accent, START_ANGLE, sweep, false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Icon(
            imageVector = if (state.armed) Icons.Filled.Check else Icons.Filled.ArrowUpward,
            contentDescription = null,
            tint = if (state.armed) accent else colors.onSurface.copy(alpha = 0.82f),
            modifier = Modifier.size(16.dp).rotate(if (state.armed) 0f else arrow.degrees),
        )
    }
}

// The small line over the chapter name; both fade in late and slide in from the ring.
@Composable
private fun Labels(
    state: ChapterPullState,
    chapterLabel: String?,
    progress: Double,
    colors: ReaderChromeColors,
    end: Boolean,
    modifier: Modifier = Modifier,
) {
    val opacity = PullOrb.labelOpacity(progress).toFloat()
    val slide = with(LocalDensity.current) { ((1f - opacity) * LABEL_SLIDE.toPx()).let { if (end) it else -it } }
    Column(
        horizontalAlignment = if (end) Alignment.End else Alignment.Start,
        modifier =
            modifier.graphicsLayer {
                alpha = opacity
                translationX = slide
            },
    ) {
        Text(
            PullToChange.caption(state),
            color = colors.onSurfaceMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
        )
        Text(
            PullToChange.title(state, chapterLabel),
            color = colors.onSurface,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            // A long chapter name ends in an ellipsis inside the pill instead of running out past its edge.
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Draws [ChapterPullHint] for [state] at the screen edge the pull comes from, clear of the system bars and the cutout, and fills the
 * space it is given without taking a touch. It pops in under the finger and, when the chapter opens, swells and fades out; a pull
 * that is let go short shrinks away. Draws nothing for a null [state] once that has played.
 */
@Composable
internal fun ChapterPullOverlay(
    state: ChapterPullState?,
    vertical: Boolean,
    reverse: Boolean,
    chapterLabel: String?,
    colors: ReaderChromeColors,
    modifier: Modifier = Modifier,
) {
    // The exit plays on the last state, so the orb leaves as the pull ended: armed or not.
    val held = remember { arrayOfNulls<Any>(2) }
    if (state != null) {
        held[0] = state
        held[1] = chapterLabel
    }
    val shown = state ?: (held[0] as? ChapterPullState) ?: return
    val label = if (state != null) chapterLabel else held[1] as? String
    val edge = PullHintPlacement.edge(shown.direction, vertical, reverse)
    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val density = LocalDensity.current
    val sides =
        with(density) { max(insets.getLeft(density, LayoutDirection.Ltr).toDp(), insets.getRight(density, LayoutDirection.Ltr).toDp()) }
    val padding =
        when (edge) {
            PullEdge.Top -> Modifier.padding(top = with(density) { insets.getTop(density).toDp() } + TOP_CLEARANCE)
            PullEdge.Bottom -> Modifier.padding(bottom = with(density) { insets.getBottom(density).toDp() } + BOTTOM_CLEARANCE)
            PullEdge.Left, PullEdge.Right -> Modifier.padding(horizontal = SIDE_CLEARANCE + sides)
        }
    Box(modifier.fillMaxSize().then(padding), contentAlignment = edge.alignment()) {
        AnimatedVisibility(
            visible = state != null,
            enter = scaleIn(spring(dampingRatio = POP_DAMPING, stiffness = Spring.StiffnessMedium), initialScale = ENTER_SCALE) + fadeIn(),
            exit =
                scaleOut(tween(EXIT_MILLIS), targetScale = if (shown.armed) OPEN_SCALE else CANCEL_SCALE) + fadeOut(tween(EXIT_MILLIS)),
        ) {
            ChapterPullHint(shown, PullHintPlacement.arrow(shown.direction, vertical, reverse), edge, label, colors)
        }
    }
}

// Absolute, not start and end: the edge is where the finger comes from on the glass, whatever the layout direction.
private fun PullEdge.alignment(): Alignment =
    when (this) {
        PullEdge.Top -> Alignment.TopCenter
        PullEdge.Bottom -> Alignment.BottomCenter
        PullEdge.Left -> AbsoluteAlignment.CenterLeft
        PullEdge.Right -> AbsoluteAlignment.CenterRight
    }

private val TOP_CLEARANCE = 96.dp
private val BOTTOM_CLEARANCE = 120.dp
private val SIDE_CLEARANCE = 12.dp
private val RING_SIZE = 36.dp
private val RING_STROKE = 3.dp
private val GLOW = 16.dp
private val LABEL_SLIDE = 8.dp
private const val ARMED_SCALE = 1.06f
private const val POP_DAMPING = 0.52f
private const val ENTER_SCALE = 0.55f
private const val OPEN_SCALE = 1.22f
private const val CANCEL_SCALE = 0.7f
private const val EXIT_MILLIS = 220
private const val FULL_TURN = 360f
private const val START_ANGLE = -90f
