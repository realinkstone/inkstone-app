package app.inkstone.ios.reader

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import app.inkstone.ios.IosImageLoader
import app.inkstone.ios.PageBands
import app.inkstone.ui.ink.InkButton
import app.inkstone.ui.ink.InkButtonKind
import app.inkstone.ui.ink.InkText
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.PageColorFilter
import moe.boundless.core.model.reader.PageFit
import moe.boundless.core.model.reader.PageHalf
import moe.boundless.core.model.reader.ZoomTransform
import moe.boundless.feature.reader.ReaderEvent
import org.koin.compose.koinInject
import kotlin.math.roundToInt

/**
 * What the comic views have learned of the pages: the aspect of each page that has drawn, by chapter and page. The rows of a strip
 * and the cells of a paged chapter are laid out from it, and a page that drew is told to the holder once.
 */
@Stable
internal class PageAspects(
    private val send: (ReaderEvent) -> Unit,
) {
    private val aspects = mutableStateMapOf<String, Double>()

    // The usual shape of a chapter's pages so far, and under [ANY] of the chapter that drew last.
    private val usual = mutableStateMapOf<String, Double>()
    private val heights = HashMap<String, Double>()
    private val counts = HashMap<String, Int>()

    fun of(
        chapterId: String,
        page: Int,
    ): Double? = aspects[key(chapterId, page)]

    /**
     * The shape to expect of a page of [chapterId] that has not drawn yet: the average of its pages that have, or of the chapter
     * before it. A strip that guesses its pages short lays out a screenful of them at once and loads them all.
     */
    fun typical(chapterId: String): Double? = usual[chapterId] ?: usual[ANY]

    fun isWide(
        chapterId: String,
        page: Int,
    ): Boolean = (of(chapterId, page) ?: 0.0) > ZoomTransform.WIDE_PAGE_ASPECT

    fun decoded(
        chapterId: String,
        page: Int,
        aspect: Double,
    ) {
        val key = key(chapterId, page)
        val old = aspects[key]
        if (old == aspect) return
        aspects[key] = aspect
        if (aspect > 0.0) {
            // Heights add up, so the average is taken of height over width.
            val sum = (heights[chapterId] ?: 0.0) + 1.0 / aspect - (if (old != null && old > 0.0) 1.0 / old else 0.0)
            val count = (counts[chapterId] ?: 0) + if (old == null) 1 else 0
            heights[chapterId] = sum
            counts[chapterId] = count
            if (sum > 0.0 && count > 0) {
                usual[chapterId] = count / sum
                usual[ANY] = count / sum
            }
        }
        send(ReaderEvent.PageDecoded(chapterId, page, aspect))
    }

    private fun key(
        chapterId: String,
        page: Int,
    ) = "$chapterId/$page"

    private companion object {
        const val ANY = ""
    }
}

private sealed interface Loaded {
    data object Waiting : Loaded

    data object Failed : Loaded

    data class Ready(
        val bitmap: ImageBitmap,
    ) : Loaded
}

/**
 * One page picture, loaded at [widthPx] wide. Until it is in, a quiet tile with the page number stands in, sized by [placeholderAspect];
 * a page that could not load offers Retry. [half] draws one side of a wide page that was split.
 */
@Composable
internal fun PagePicture(
    ref: ImageRef,
    widthPx: Int,
    number: Int,
    onDecoded: (Double) -> Unit,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    alignment: Alignment = Alignment.Center,
    half: PageHalf = PageHalf.Whole,
    filter: ColorFilter? = null,
    ink: Color = Color.White,
) {
    val loader = koinInject<IosImageLoader>()
    var attempt by remember(ref) { mutableIntStateOf(0) }
    val loaded by produceState<Loaded>(Loaded.Waiting, ref, widthPx, attempt) {
        if (widthPx <= 0) return@produceState
        value = Loaded.Waiting
        // A picture with no size cannot be scaled to the page (the drawing would divide by it), so it counts as not loaded.
        val picture = loader.load(ref, widthPx, pageWidth = true)?.takeIf { it.width > 0 && it.height > 0 }
        value = picture?.let { Loaded.Ready(it) } ?: Loaded.Failed
    }
    val latest by rememberUpdatedState(onDecoded)
    when (val shown = loaded) {
        is Loaded.Ready -> {
            val bitmap = shown.bitmap
            LaunchedEffect(bitmap) { latest(bitmap.width.toDouble() / bitmap.height.coerceAtLeast(1)) }
            val painter =
                remember(bitmap, half) {
                    if (half == PageHalf.Whole || bitmap.width < 2) {
                        BitmapPainter(bitmap)
                    } else {
                        val w = bitmap.width / 2
                        BitmapPainter(bitmap, IntOffset(if (half == PageHalf.Left) 0 else bitmap.width - w, 0), IntSize(w, bitmap.height))
                    }
                }
            Image(painter, "Page $number", modifier, alignment, contentScale, colorFilter = filter)
        }

        Loaded.Waiting -> {
            Box(modifier, Alignment.Center) { BasicText("$number", style = InkText.small().copy(color = ink.copy(alpha = 0.5f))) }
        }

        Loaded.Failed -> {
            Box(modifier, Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    BasicText("Page $number could not load", style = InkText.small().copy(color = ink.copy(alpha = 0.7f)))
                    Spacer(Modifier.height(10.dp))
                    InkButton("Retry", { attempt++ }, kind = InkButtonKind.Ghost)
                }
            }
        }
    }
}

private sealed interface LoadedBands {
    data object Waiting : LoadedBands

    data object Failed : LoadedBands

    data class Ready(
        val page: PageBands,
    ) : LoadedBands
}

/**
 * One page of a strip, drawn across the full width of its box from bands (see [PageBands]). [visible] answers which part of the
 * box is near the screen, top and bottom in pixels from the box's own top, or null when that is not known: bands outside it are
 * not drawn, so they never become textures. The stand-ins while it loads and when it fails are those of [PagePicture].
 */
@Composable
internal fun BandedPage(
    ref: ImageRef,
    widthPx: Int,
    number: Int,
    onDecoded: (Double) -> Unit,
    visible: () -> IntRange?,
    modifier: Modifier = Modifier,
    filter: ColorFilter? = null,
    ink: Color = Color.White,
) {
    val loader = koinInject<IosImageLoader>()
    var attempt by remember(ref) { mutableIntStateOf(0) }
    val loaded by produceState<LoadedBands>(LoadedBands.Waiting, ref, widthPx, attempt) {
        if (widthPx <= 0) return@produceState
        value = LoadedBands.Waiting
        value = loader.loadBands(ref, widthPx)?.let { LoadedBands.Ready(it) } ?: LoadedBands.Failed
    }
    val latest by rememberUpdatedState(onDecoded)
    when (val shown = loaded) {
        is LoadedBands.Ready -> {
            val page = shown.page
            LaunchedEffect(page) { latest(page.width.toDouble() / page.height.coerceAtLeast(1)) }
            Spacer(
                modifier
                    .semantics { contentDescription = "Page $number" }
                    // Until the row has the page's real height the picture is taller than its box.
                    .clipToBounds()
                    .drawBehind {
                        if (page.width <= 0 || size.width <= 0f) return@drawBehind
                        // Scaled by the width alone, like the whole picture was. Each band ends on the pixel the next starts on.
                        val scale = size.width / page.width
                        val wide = size.width.roundToInt()
                        val near = visible()
                        var top = 0
                        for (band in page.bands) {
                            val from = (top * scale).roundToInt()
                            val to = ((top + band.height) * scale).roundToInt()
                            top += band.height
                            if (to <= from) continue
                            if (near != null && (to < near.first || from > near.last)) continue
                            drawImage(band, dstOffset = IntOffset(0, from), dstSize = IntSize(wide, to - from), colorFilter = filter)
                        }
                    },
            )
        }

        LoadedBands.Waiting -> {
            Box(modifier, Alignment.Center) { BasicText("$number", style = InkText.small().copy(color = ink.copy(alpha = 0.5f))) }
        }

        LoadedBands.Failed -> {
            Box(modifier, Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    BasicText("Page $number could not load", style = InkText.small().copy(color = ink.copy(alpha = 0.7f)))
                    Spacer(Modifier.height(10.dp))
                    InkButton("Retry", { attempt++ }, kind = InkButtonKind.Ghost)
                }
            }
        }
    }
}

/** How a page fits its box, as Compose scales it. */
internal fun contentScaleOf(fit: PageFit): ContentScale =
    when (fit) {
        PageFit.Contain -> ContentScale.Fit
        PageFit.Fill -> ContentScale.FillBounds
        PageFit.FitWidth -> ContentScale.FillWidth
        PageFit.FitHeight -> ContentScale.FillHeight
        PageFit.None -> ContentScale.None
    }

/**
 * The colour filter of the pages as one matrix: saturation, brightness and contrast, the paper cast and invert, in the order the
 * shared filter gives them. Null when nothing would change.
 */
internal fun pageFilterOf(settings: ComicReaderSettings): ColorFilter? {
    val stages =
        PageColorFilter.stages(
            brightness = settings.brightness,
            contrast = settings.contrast,
            saturation = settings.saturation,
            grayscale = settings.grayscale,
            invert = settings.invert,
            paperEffect = settings.paperEffect,
        )
    if (stages.isEmpty()) return null
    var result = stages.first()
    for (i in 1 until stages.size) result = multiply(stages[i], result)
    return ColorFilter.colorMatrix(ColorMatrix(FloatArray(result.size) { result[it].toFloat() }))
}

// The matrix that does [first] and then [second], 4 by 5 and row major, offsets carried through.
private fun multiply(
    second: DoubleArray,
    first: DoubleArray,
): DoubleArray {
    val out = DoubleArray(ROWS * COLUMNS)
    for (r in 0 until ROWS) {
        for (c in 0 until COLUMNS) {
            var sum = if (c == COLUMNS - 1) second[r * COLUMNS + (COLUMNS - 1)] else 0.0
            for (k in 0 until ROWS) sum += second[r * COLUMNS + k] * first[k * COLUMNS + c]
            out[r * COLUMNS + c] = sum
        }
    }
    return out
}

private const val ROWS = 4
private const val COLUMNS = 5

/** The page colour behind the pictures and the ink drawn on it. */
internal fun pageColorsOf(
    settings: ComicReaderSettings,
    themePaper: Color,
    themeInk: Color,
): Pair<Color, Color> {
    val colors = settings.imageBackground.resolve(argbOf(themePaper), argbOf(themeInk))
    return Color(colors.background) to Color(colors.foreground)
}

private fun argbOf(color: Color): Int {
    val a = (color.alpha * 255).toInt()
    val r = (color.red * 255).toInt()
    val g = (color.green * 255).toInt()
    val b = (color.blue * 255).toInt()
    return (a shl 24) or (r shl 16) or (g shl 8) or b
}

/** The tint laid over the pages when the image dimmer is on. */
@Composable
internal fun PageDimmer(
    settings: ComicReaderSettings,
    modifier: Modifier,
) {
    if (!settings.dimmerEnabled) return
    val alpha = (settings.dimmerOpacity / PERCENT).toFloat().coerceIn(0f, MAX_DIM)
    Box(modifier.background(Color(settings.dimmerColor.argb).copy(alpha = alpha)))
}

private const val PERCENT = 100.0
private const val MAX_DIM = 0.9f
