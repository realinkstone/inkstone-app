package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.DrawResult
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.AmbientField
import moe.boundless.kmp.ui.theme.PanelTheme
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel
import kotlin.math.roundToInt

/** One soft blob of the ambient field, in dp from the top left of the backdrop. */
@Immutable
internal data class AmbientBlob(
    /** Distance of the center from the left edge. */
    val x: Float,
    /** Distance of the center from the top edge. */
    val y: Float,
    /** The radius of the radial gradient. */
    val radius: Float,
    /** The brand stop the blob is made from. */
    val color: Int,
)

/** The static frame of the ambient field (design 3.9) as blobs. Pure, on the numbers of [AmbientField]. */
internal object AmbientBackdropRecipe {
    /** One blob per brand stop for a [widthDp] by [heightDp] backdrop, at the static time of the field. */
    fun blobs(
        widthDp: Float,
        heightDp: Float,
        brand: List<Int>,
    ): List<AmbientBlob> {
        if (widthDp <= 0f || heightDp <= 0f) return emptyList()
        val radius = AmbientField.radius(widthDp.toDouble(), heightDp.toDouble()).toFloat()
        val centers = AmbientField.centers(widthDp.toDouble(), heightDp.toDouble(), count = brand.size)
        return brand.mapIndexed { i, color -> AmbientBlob(centers[i].x.toFloat(), centers[i].y.toFloat(), radius, color) }
    }
}

// A function object with value equality, so the cache survives a recomposition that builds an equal block.
private data class AmbientBlock(
    val background: Int,
    val brand: List<Int>,
) : (CacheDrawScope) -> DrawResult {
    override fun invoke(scope: CacheDrawScope): DrawResult = scope.buildAmbient(this)
}

private fun CacheDrawScope.buildAmbient(block: AmbientBlock): DrawResult {
    val d = density
    val width = size.width.roundToInt().coerceAtLeast(1)
    val height = size.height.roundToInt().coerceAtLeast(1)
    // The field is four soft gradients that cover the whole screen, which a mid range GPU re-shades on every frame of every scroll. It is
    // static, so it is painted once into a small picture (the gradients are smooth, a quarter of the size shows no difference) and the
    // screen only stretches that picture over itself, one textured rectangle for the price of four gradient passes.
    val picture = AmbientPictures.of(block, width, height, d)
    return onDrawBehind {
        drawImage(picture, dstSize = IntSize(width, height), filterQuality = FilterQuality.Low)
    }
}

/** The pictures of the ambient field already painted, the last few: a page is opened often and the field only changes with the look or the window. */
private object AmbientPictures {
    private const val KEPT = 4
    private const val SHRINK = 4

    private data class Key(
        val block: AmbientBlock,
        val width: Int,
        val height: Int,
    )

    private val kept = LinkedHashMap<Key, ImageBitmap>(KEPT, 0.75f, true)

    fun of(
        block: AmbientBlock,
        width: Int,
        height: Int,
        density: Float,
    ): ImageBitmap {
        val key = Key(block, width, height)
        synchronized(kept) {
            kept[key]?.let { return it }
        }
        val made = paint(block, width, height, density)
        synchronized(kept) {
            kept[key] = made
            while (kept.size > KEPT) kept.remove(kept.keys.first())
        }
        return made
    }

    private fun paint(
        block: AmbientBlock,
        width: Int,
        height: Int,
        density: Float,
    ): ImageBitmap {
        val w = (width / SHRINK).coerceAtLeast(1)
        val h = (height / SHRINK).coerceAtLeast(1)
        val scale = w.toFloat() / width
        val blobs = AmbientBackdropRecipe.blobs(width / density, height / density, block.brand)
        val bitmap = ImageBitmap(w, h)
        val page = Color(block.background)
        CanvasDrawScope().draw(Density(density * scale), LayoutDirection.Ltr, Canvas(bitmap), Size(w.toFloat(), h.toFloat())) {
            drawRect(page)
            for (blob in blobs) {
                val center = Offset(blob.x * density * scale, blob.y * density * scale)
                val radius = blob.radius * density * scale
                val colors = AmbientField.blobColors(blob.color)
                val stops = Array(colors.size) { AmbientField.stops[it].toFloat() to Color(colors[it]) }
                drawCircle(Brush.radialGradient(*stops, center = center, radius = radius), radius = radius, center = center)
            }
        }
        return bitmap
    }
}

/**
 * The static ambient field as a modifier: the page color and one soft radial blob per brand stop, drawn in one cached layer and
 * never animated. It gives painted glass color to sit on. Absent (the modifier unchanged) when the look has no ambient backdrop,
 * which is Normal and any look with effects reduced.
 */
internal fun Modifier.ambientBackdrop(theme: PanelTheme): Modifier =
    if (theme.ambient) drawWithCache(AmbientBlock(theme.look.surface.background, theme.look.accent.brand)) else this

/** The ambient backdrop as a box that fills what its [modifier] gives it, or draws nothing when the look has none. */
@Composable
internal fun AmbientBackdrop(modifier: Modifier = Modifier) {
    val theme = MaterialTheme.panel
    val background = LocalAppBackground.current
    if (background != null && theme.ambient) {
        // The reader chose artwork: it stands in the place of the field and gives the glass its color.
        ArtworkBackdrop(background, modifier)
        return
    }
    // Remembered: drawWithCache rebuilds for every new block, and a block is new each time the modifier is made.
    val backdrop = remember(theme) { Modifier.ambientBackdrop(theme) }
    Box(modifier.then(backdrop))
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun AmbientBackdropPreview() = PreviewLooks { AmbientBackdrop(Modifier.fillMaxWidth().height(360.dp)) }
