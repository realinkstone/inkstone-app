package moe.boundless.kmp.series.page

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import moe.boundless.core.model.series.SeriesBannerLook
import moe.boundless.feature.series.SeriesBanner
import moe.boundless.kmp.ui.theme.panel
import kotlin.math.roundToInt

/**
 * The cover as a soft banner behind a title's Info page, fading out toward the content. Fill the page with it, behind the scrolling
 * content: it is as tall as its range says of the width it is given and touches nothing. The softening is a small decode drawn
 * stretched with a smooth filter, which costs no effect. A cover the content rules blur or hide never gets here ([SeriesBanner] is
 * null then). [scrolled] says how far the page has moved, read while drawing: the banner moves with the page, or stays put and
 * fades as the page scrolls past its height.
 */
@Composable
internal fun SeriesCoverBanner(
    banner: SeriesBanner,
    scrolled: () -> Float,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    val scrim =
        remember(theme) {
            if (theme.isGlass) {
                Color.Black.copy(
                    alpha = BannerRecipes.SCRIM_GLASS,
                )
            } else {
                theme.background.copy(alpha = BannerRecipes.SCRIM_FLAT)
            }
        }
    val context = LocalContext.current
    val density = LocalDensity.current
    val look = banner.look
    val factor = banner.range.heightFactor
    BoxWithConstraints(modifier = modifier.fillMaxSize().clipToBounds()) {
        val heightPx = BannerRecipes.heightPx(with(density) { maxWidth.toPx() }, factor)
        val decodeWidth = BannerRecipes.decodeWidthPx(look.sigma)
        val request =
            remember(banner.cover, decodeWidth, factor) {
                ImageRequest
                    .Builder(context)
                    .data(banner.cover)
                    .size(decodeWidth, (decodeWidth * factor).roundToInt())
                    .build()
            }
        // The scrim belongs to a picture: before it arrives nothing is drawn, so no tint flashes over the page.
        val loaded = remember(request) { mutableStateOf(false) }
        val linked = banner.scrollsWithContent
        AsyncImage(
            model = request,
            contentDescription = null,
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(with(density) { heightPx.toDp() })
                    .graphicsLayer {
                        translationY = if (linked) -scrolled() else 0f
                        alpha = if (linked) 1f else SeriesBannerLook.pinnedOpacity(scrolled(), heightPx)
                        compositingStrategy = CompositingStrategy.Offscreen
                    }.drawWithCache {
                        val mask = fadeMask(look)
                        onDrawWithContent {
                            drawContent()
                            if (loaded.value) {
                                drawRect(scrim)
                                drawRect(mask, blendMode = BlendMode.DstIn)
                            }
                        }
                    },
            alignment = Alignment.TopCenter,
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.High,
            onSuccess = { loaded.value = true },
        )
    }
}

/** The fade of a banner: the look's top opacity easing to nothing at its transition point. DstIn keeps the art where it is opaque. */
internal fun fadeMask(look: SeriesBannerLook): Brush =
    Brush.verticalGradient(
        0f to Color.Black.copy(alpha = look.topAlpha),
        look.fadeEnd to Color.Transparent,
        1f to Color.Transparent,
    )
