package moe.boundless.desktop.ui.browse

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import moe.boundless.core.common.AdaptiveGrid
import moe.boundless.desktop.ui.common.EdgeReach
import moe.boundless.desktop.ui.common.FitGrid
import moe.boundless.desktop.ui.common.FitSpec
import moe.boundless.desktop.ui.common.progressiveFadingEdges
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.panel.FadingEdges
import moe.boundless.kmp.ui.panel.LocalSeenRows
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.panel

/**
 * The scroll and motion polish of Browse, Search and History in one place: the soft edges lists end in, the entrance of a cover that
 * first shows, the shimmer of a placeholder, and the fade of a state that replaces a list. Everything here reads the scroll or the
 * clock while drawing (never while composing), so a scroll frame recomposes nothing, and it holds still while the reader has
 * Reduce Visual Effects on.
 */
internal object ScrollEdges {
    /** How far a list fades in from the bottom edge it is cut at, so rows end softly and not on a line. */
    val BOTTOM_FADE = FadingEdges.PAGE_FADE

    /**
     * How much of the top fade shows: none while the list rests at its top (the first row is whole), the whole fade once the list has
     * moved one fade length, and a ramp between. Pure, so a test pins it.
     */
    fun topStrength(
        firstIndex: Int,
        firstOffsetPx: Int,
        fadePx: Float,
    ): Float =
        when {
            firstIndex > 0 -> 1f
            fadePx <= 0f -> if (firstOffsetPx > 0) 1f else 0f
            else -> (firstOffsetPx / fadePx).coerceIn(0f, 1f)
        }
}

/** The soft edges of a grid that scrolls under the page header: it fades out toward the top once moved, and toward the bottom edge. */
@Composable
internal fun Modifier.softScrollEdges(state: LazyGridState): Modifier {
    if (rememberReduceMotion()) return this
    val fadePx = with(LocalDensity.current) { FadingEdges.LIST_FADE.toPx() }
    val bottomPx = with(LocalDensity.current) { ScrollEdges.BOTTOM_FADE.toPx() }
    return progressiveFadingEdges(
        topOpaqueFrom = FadingEdges.LIST_FADE,
        topStrength = { ScrollEdges.topStrength(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, fadePx) },
        bottomFade = ScrollEdges.BOTTOM_FADE,
        bottomStrength = { EdgeReach.strength(EdgeReach.below(state), bottomPx) },
    )
}

/** The same soft edges for a lazy column. A [blur] of 0 is the painted fade, and above 1 a heavier blur. */
@Composable
internal fun Modifier.softScrollEdges(
    state: LazyListState,
    blur: Float = 1f,
): Modifier {
    if (rememberReduceMotion()) return this
    val fadePx = with(LocalDensity.current) { FadingEdges.LIST_FADE.toPx() }
    val bottomPx = with(LocalDensity.current) { ScrollEdges.BOTTOM_FADE.toPx() }
    return progressiveFadingEdges(
        topOpaqueFrom = FadingEdges.LIST_FADE,
        topStrength = { ScrollEdges.topStrength(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, fadePx) },
        bottomFade = ScrollEdges.BOTTOM_FADE,
        bottomStrength = { EdgeReach.strength(EdgeReach.below(state), bottomPx) },
        strength = blur,
    )
}

private const val RISE_DP = 14f
private const val FROM_SCALE = 0.985f
private const val SETTLE_MS = 300
private const val BEAT_MS = 30L
private const val BEATS = 6

// The easing of the kit's cinematic entrance: a fast start that settles gently.
private val RiseEasing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/**
 * Where a cover or a row first shows: it rises a little and settles a beat after the one before it, as the Mac and Android lists do
 * (the kit's cinematic appear), at the speed of a desktop. A key plays once, so scrolling back up does not play it again; under
 * Reduce Visual Effects it holds still. Only the cells that play it hold an animation.
 */
@Composable
internal fun Modifier.appearOnFirstShow(
    key: Any,
    index: Int,
): Modifier {
    val reduced = rememberReduceMotion()
    val seen = LocalSeenRows.current
    val progress = remember(key, reduced) { if (reduced || seen.contains(key)) null else Animatable(0f) }
    LaunchedEffect(key, reduced) {
        seen.add(key)
        if (progress != null) {
            delay((index % BEATS) * BEAT_MS)
            progress.animateTo(1f, tween(SETTLE_MS, easing = RiseEasing))
        }
    }
    if (progress == null) return this
    return graphicsLayer {
        val p = progress.value
        if (p < 1f) {
            alpha = p
            translationY = (1f - p) * RISE_DP * density
            val scale = FROM_SCALE + (1f - FROM_SCALE) * p
            scaleX = scale
            scaleY = scale
        }
    }
}

private const val ENTER_MS = 200

/** A state that takes the place of a list (empty, failed) fades in and does not blink on. It holds still under Reduce Visual Effects. */
@Composable
internal fun Modifier.fadeInOnShow(): Modifier {
    val reduced = rememberReduceMotion()
    val progress = remember(reduced) { if (reduced) null else Animatable(0f) }
    LaunchedEffect(progress) { progress?.animateTo(1f, tween(ENTER_MS)) }
    if (progress == null) return this
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * RISE_DP * 0.5f * density
    }
}

private const val SHIMMER_MS = 1300
private const val SHIMMER_BAND = 0.6f
private const val SHIMMER_PEAK = 0.07f

/** The position of the shimmer's band, 0 to 1 over a cycle. It stands still at the middle while effects are reduced. */
@Composable
internal fun rememberShimmerPhase(): State<Float> {
    val reduced = rememberReduceMotion()
    if (reduced) {
        return remember {
            object : State<Float> {
                override val value: Float get() = 0.5f
            }
        }
    }
    val transition = rememberInfiniteTransition(label = "shimmer")
    return transition.animateFloat(
        0f,
        1f,
        infiniteRepeatable(tween(SHIMMER_MS, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
}

/**
 * The fill of a placeholder: a quiet wash of the text color with a soft band of light sweeping across it. The phase is read while
 * drawing, so the sweep costs no recomposition, and one phase serves every placeholder of a screen.
 */
@Composable
internal fun Modifier.shimmerFill(
    phase: State<Float>,
    shape: Shape,
): Modifier {
    val theme = MaterialTheme.panel
    val base = remember(theme) { theme.text.copy(alpha = 0.08f) }
    val peak = remember(theme) { theme.text.copy(alpha = 0.08f + SHIMMER_PEAK) }
    return this.clip(shape).drawWithCache {
        onDrawBehind {
            drawRect(base)
            val band = size.width * SHIMMER_BAND
            val start = -band + (size.width + band) * phase.value
            drawRect(
                Brush.linearGradient(
                    colors = listOf(Color.Transparent, peak, Color.Transparent),
                    start = Offset(start, 0f),
                    end = Offset(start + band, size.height * 0.25f),
                ),
            )
        }
    }
}

private const val SKELETON_COVERS = 120
private const val COVER_RATIO = 2f / 3f
private val CAPTION_HEIGHT = 10.dp

/**
 * The first page of a catalog while it is on its way: covers in the grid's own columns, shimmering, where the grid will be. It does
 * not scroll, and the reader's grid size sets its columns as it sets the real grid's.
 */
@Composable
internal fun GridSkeleton(
    gridScale: Float,
    label: String,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    val phase = rememberShimmerPhase()
    val spec = remember(gridScale) { FitSpec.around((AdaptiveGrid.TABLET_TILE_WIDTH * gridScale).dp) }
    FitGrid(
        spec = spec,
        modifier = modifier.fillMaxSize().testTag(BrowseTags.SKELETON).semantics { contentDescription = label },
        userScrollEnabled = false,
        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp, end = 12.dp),
    ) {
        items(SKELETON_COVERS, key = { it }, contentType = { "skeleton" }) {
            Column(Modifier.fillMaxWidth().padding(4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.fillMaxWidth().aspectRatio(COVER_RATIO).shimmerFill(phase, theme.shapes.cover))
                Box(Modifier.fillMaxWidth(0.8f).height(CAPTION_HEIGHT).shimmerFill(phase, theme.shapes.button))
            }
        }
    }
}
