package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import moe.boundless.core.images.ImageRef
import moe.boundless.desktop.ui.LocalImageLoader
import moe.boundless.kmp.ui.theme.panel
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.MaskFilter
import org.jetbrains.skia.Paint
import org.jetbrains.skia.RRect
import kotlin.math.roundToInt

// The surface kit of the Android app is compiled into this module from its source (see `sharedKit` in the build file). These are the
// few pieces it names that belong to the platform, written again here for the desktop.

/** The platform half of a painted shadow: the blurred rounded rectangle of [plan] in an 8 bit bitmap, black, for the tint to color. */
internal fun shadowMask(plan: ShadowPlan): ImageBitmap {
    val bitmap = Bitmap()
    bitmap.allocPixels(ImageInfo(plan.bitmapWidth, plan.bitmapHeight, ColorType.ALPHA_8, ColorAlphaType.PREMUL))
    val paint = Paint().apply { isAntiAlias = true }
    if (plan.sigma > PanelSurfaces.SKIA_MIN_SIGMA) paint.maskFilter = MaskFilter.makeBlur(FilterBlurMode.NORMAL, plan.sigma)
    Canvas(bitmap).drawRRect(RRect.makeLTRB(plan.rectLeft, plan.rectTop, plan.rectRight, plan.rectBottom, plan.corner), paint)
    return bitmap.asComposeImage()
}

private fun Bitmap.asComposeImage(): ImageBitmap =
    org.jetbrains.skia.Image
        .makeFromBitmap(this)
        .toComposeImageBitmap()

/** The logo, `brand_logo.png`: the app icon's own art, the picture Android's `ic_launcher_art` holds. */
private val brandLogo: ImageBitmap by lazy {
    val stream = checkNotNull(Thread.currentThread().contextClassLoader?.getResourceAsStream("brand_logo.png")) { "brand_logo.png" }
    org.jetbrains.skia.Image
        .makeFromEncoded(stream.use { it.readBytes() })
        .toComposeImageBitmap()
}

/** The platform half of [BrandMark]: the logo, filtered high so a small mark keeps its page lines. */
@Composable
internal fun brandArt(): Painter = remember { BitmapPainter(brandLogo, filterQuality = FilterQuality.High) }

/** The artwork the reader chose to stand behind the app: the picture and how strongly it shows. */
@Immutable
internal data class AppBackground(
    val artwork: ImageRef,
    val opacity: Float,
    val overlay: Float,
    val sigma: Double,
) {
    companion object {
        /** The wash over the artwork at its top and at its foot, as an alpha of the page color. */
        const val WASH_TOP = 0.35f
        const val WASH_BOTTOM = 0.78f
    }
}

internal val LocalAppBackground = staticCompositionLocalOf<AppBackground?> { null }

/**
 * The artwork behind the page and a wash of the page color over it, so the glass keeps its contrast. The softening is a small decode
 * drawn stretched with a smooth filter, which costs no blur effect over the whole window and is drawn once per size.
 */
@Composable
internal fun ArtworkBackdrop(
    background: AppBackground,
    modifier: Modifier = Modifier,
) {
    val page = Color(MaterialTheme.panel.look.surface.background)
    val loader = LocalImageLoader.current
    val side = artworkDecodeWidthPx(background.sigma) * ARTWORK_ASPECT
    val picture by produceState<ImageBitmap?>(null, background.artwork, side, loader) {
        value = if (loader != null) loader.load(background.artwork, side) else null
    }
    val wash =
        remember(page, background.overlay) {
            Brush.verticalGradient(
                listOf(
                    page.copy(alpha = AppBackground.WASH_TOP * background.overlay),
                    page.copy(alpha = AppBackground.WASH_BOTTOM * background.overlay),
                ),
            )
        }
    Box(
        modifier.clipToBounds().background(page).drawWithContent {
            drawContent()
            drawRect(wash)
        },
    ) {
        picture?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                alignment = Alignment.TopCenter,
                contentScale = ContentScale.Crop,
                alpha = background.opacity,
                filterQuality = FilterQuality.High,
            )
        }
    }
}

private const val ARTWORK_ASPECT = 2

private const val DECODE_PX = 480
private const val MIN_DECODE_PX = 24
private const val SOFT_SIGMA = 0.05
private const val SHRINK_PER_SIGMA = 0.5

/** The width to decode the artwork at for a blur of [sigma]: soft art needs no more than a sliver. */
private fun artworkDecodeWidthPx(sigma: Double): Int =
    if (sigma >= SOFT_SIGMA) maxOf(MIN_DECODE_PX, (DECODE_PX / (1 + sigma * SHRINK_PER_SIGMA)).roundToInt()) else DECODE_PX
