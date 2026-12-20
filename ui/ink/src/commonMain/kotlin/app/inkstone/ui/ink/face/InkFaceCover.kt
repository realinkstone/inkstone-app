package app.inkstone.ui.ink.face

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.inkstone.ui.ink.InkMotion
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Given the picture a cover loader decoded. Loaders scale a big picture down and never scale a small one up, so a picture far under
 * the box says the source only has a small file. Null where no one asks.
 */
public val LocalCoverPixels: ProvidableCompositionLocal<((ImageBitmap) -> Unit)?> = staticCompositionLocalOf { null }

/** Where a cover goes in its box. Pure, so a test pins it. */
internal object CoverFit {
    /** Cropped to fill, a cover stretched past this many screen pixels per picture pixel goes soft. */
    const val MAX_STRETCH = 2f

    /** A box narrower than this is a phone: its art is always edge to edge, soft or not. */
    const val ASIDE_FROM_DP = 600f

    /** Where the face sits down the box, and where the eye is taken to be when no face is found. */
    const val FACE_AT = 0.42f

    /** Where the face sits in a band of the box that words and washes leave clear: a little above its middle, so the chin stays clear. */
    const val FACE_IN_BAND = 0.45f
    val NO_FACE = Offset(0.5f, 0.3f)

    /**
     * Whether a [source] picture is too small to fill a [boxW] by [boxH] pixel box and the box is wide enough to show it whole at
     * one side instead. [density] is pixels per dp.
     */
    fun aside(
        source: IntSize,
        boxW: Float,
        boxH: Float,
        density: Float,
    ): Boolean {
        if (source.width <= 0 || source.height <= 0 || boxW <= 0f || boxH <= 0f || boxW < ASIDE_FROM_DP * density) return false
        val whole = boxH * source.width / source.height
        return maxOf(boxW / source.width, boxH / source.height) > MAX_STRETCH && boxW > whole * 1.3f
    }

    /** Where down a box of [boxH] the face is put, when [clear] is the part of the box, as fractions from its top, that nothing covers. */
    fun faceAt(
        boxH: Float,
        clear: ClosedFloatingPointRange<Float>,
    ): Float =
        if (clear.start <= 0f && clear.endInclusive >= 1f) {
            boxH * FACE_AT
        } else {
            boxH * (clear.start + (clear.endInclusive - clear.start) * FACE_IN_BAND)
        }

    /**
     * The size and place of a [source] picture cropped to fill the box with [focus] kept in view. [clear] is the part of the box, as
     * fractions from its top, that no words or wash cover: the face is put in it, so a title or a fade never lands on the face.
     * [spread] is how tall the faces stand together, as a fraction of the picture height.
     */
    fun fill(
        source: IntSize,
        boxW: Float,
        boxH: Float,
        focus: Offset,
        clear: ClosedFloatingPointRange<Float> = 0f..1f,
        spread: Float = 0f,
    ): Pair<IntSize, IntOffset> {
        val scale = maxOf(boxW / source.width, boxH / source.height)
        val w = source.width * scale
        val h = source.height * scale
        val x = (boxW * 0.5f - focus.x * w).coerceIn(minOf(0f, boxW - w), 0f)
        val bandTop = boxH * clear.start
        val bandH = boxH * (clear.endInclusive - clear.start)
        val group = spread * h
        // Faces that fit the clear band are centred in it; a group taller than the band keeps its top, so the heads show.
        val y =
            if (group > bandH) {
                bandTop - (focus.y * h - group / 2f)
            } else {
                faceAt(boxH, clear) - focus.y * h
            }.coerceIn(minOf(0f, boxH - h), 0f)
        return IntSize(w.roundToInt(), h.roundToInt()) to IntOffset(x.roundToInt(), y.roundToInt())
    }
}

/**
 * A cover filling its box, drawn by [draw], cropped so the face on it stays in view. When the source has only a small file and the
 * box is wider than a phone, the cover is shown whole at the end side, melting into a soft glow of itself. With [glowOnly] such a box keeps just
 * the glow, and with [showWhole] off it is always cropped to fill instead. A hidden cover ([blurred]) is drawn as it is. [clear] is the part of the box, from its top, left clear of words and washes: the face is framed in it.
 */
@Composable
public fun InkFaceCover(
    key: String?,
    blurred: Boolean,
    modifier: Modifier = Modifier,
    group: String? = null,
    glowOnly: Boolean = false,
    showWhole: Boolean = true,
    clear: ClosedFloatingPointRange<Float> = 0f..1f,
    draw: @Composable (Modifier) -> Unit,
) {
    if (key == null || blurred) {
        Box(modifier) { draw(Modifier.fillMaxSize()) }
        return
    }
    val source = group ?: hostOf(key)
    var picture by remember(key) { mutableStateOf<ImageBitmap?>(null) }
    // A cover framed before starts where its faces are; one seen the first time slides there once they are found.
    val start = remember(key) { FaceFocus.known(source, key)?.subject }
    val focus = remember(key) { Animatable(start?.at ?: CoverFit.NO_FACE, Offset.VectorConverter) }
    val spread = remember(key) { Animatable(start?.spread ?: 0f) }
    val density = LocalDensity.current
    LaunchedEffect(key, picture) {
        val shown = picture ?: return@LaunchedEffect
        val found = FaceFocus.of(source, key, shown)
        val to = found?.at ?: CoverFit.NO_FACE
        val tall = found?.spread ?: 0f
        launch { focus.animateTo(to, tween(SLIDE_MS, easing = InkMotion.Standard)) }
        launch { spread.animateTo(tall, tween(SLIDE_MS, easing = InkMotion.Standard)) }
    }
    BoxWithConstraints(modifier.clipToBounds()) {
        val boxW = constraints.maxWidth.toFloat()
        val boxH = constraints.maxHeight.toFloat()
        val picked = picture?.let { IntSize(it.width, it.height) } ?: IntSize.Zero
        val aside = showWhole && CoverFit.aside(picked, boxW, boxH, density.density)
        val placed =
            when {
                aside -> {
                    Modifier.fillMaxSize().blur(GLOW_BLUR).alpha(GLOW_ALPHA)
                }

                picked == IntSize.Zero -> {
                    Modifier.fillMaxSize()
                }

                else -> {
                    // The size never depends on the faces, so only the offset follows the slide, read while placing.
                    val size = CoverFit.fill(picked, boxW, boxH, CoverFit.NO_FACE, clear).first
                    Modifier
                        .wrapContentSize(Alignment.TopStart, unbounded = true)
                        .offset { CoverFit.fill(picked, boxW, boxH, focus.value, clear, spread.value).second }
                        .size(with(density) { size.width.toDp() }, with(density) { size.height.toDp() })
                }
            }
        // The biggest picture seen: a smaller box asks the loader for less.
        val keep: (ImageBitmap) -> Unit = { if (it.width >= (picture?.width ?: 0)) picture = it }
        CompositionLocalProvider(LocalCoverPixels provides keep) { draw(placed) }
        if (aside && !glowOnly) {
            val whole = boxH * picked.width / picked.height
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .size(with(density) { whole.toDp() }, maxHeight)
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        drawRect(EDGES, blendMode = BlendMode.DstIn)
                    },
            ) { draw(Modifier.fillMaxSize()) }
        }
    }
}

private val EDGES =
    Brush.horizontalGradient(0f to Color.Transparent, 0.3f to Color.Black, 0.82f to Color.Black, 1f to Color.Transparent)

// A cover with no source named is grouped by the host it came from.
private fun hostOf(url: String): String = url.substringAfter("://").substringBefore('/').substringBefore('?')

private const val SLIDE_MS = 520
private val GLOW_BLUR = 40.dp
private const val GLOW_ALPHA = 0.55f
