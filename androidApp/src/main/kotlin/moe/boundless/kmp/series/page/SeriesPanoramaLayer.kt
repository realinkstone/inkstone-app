package moe.boundless.kmp.series.page

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import kotlinx.coroutines.delay
import moe.boundless.core.model.panorama.CoverPanorama
import moe.boundless.core.model.panorama.PanoramaLook
import moe.boundless.feature.series.SeriesPanorama
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.theme.panel
import kotlin.math.min
import kotlin.time.DurationUnit
import kotlin.time.TimeSource

/** The numbers of the panorama that are about Android and not about the cover. Pure, so a test pins them. */
internal object PanoramaRecipes {
    /** The pose is read this often. The drift is so slow (a fraction of a dp a second) that more steps only cost power. */
    const val STEP_MILLIS = 100L

    /** The fade in as the page opens, in milliseconds. */
    const val FADE_MILLIS = 600

    /** The cover is drawn toward the top of the picture, where the faces are: a vertical alignment bias of 0.35 of the slack. */
    val VERTICAL_BIAS: Float = 2f * CoverPanorama.VERTICAL_BIAS.toFloat() - 1f

    /** The two pans as a share of the box, at a zoom: never more than the window has to spare (the Flutter `panoramaSrcRect`). */
    fun panShareX(scale: Double): Double = min(0.4 * (1 - 1 / scale), CoverPanorama.PAN_X_SHARE)

    fun panShareY(scale: Double): Double = min(0.3 * (1 - 1 / scale), CoverPanorama.PAN_Y_SHARE)

    /** The height of the banner for a page [pageHeightDp] tall under a top inset of [topInsetDp], in the glass look or the flat one. */
    fun bannerHeightDp(
        glass: Boolean,
        pageHeightDp: Double,
        topInsetDp: Double,
    ): Double = if (glass) CoverPanorama.glassBannerHeight(pageHeightDp) else CoverPanorama.flatBannerHeight(topInsetDp)

    /** The stops of the mask over the banner: the fade of the glass, or the flat weight of the cover over the page color. */
    fun maskStops(
        glass: Boolean,
        look: PanoramaLook,
    ): List<Pair<Float, Float>> =
        if (glass) {
            CoverPanorama.glassRowFractions(look).zip(CoverPanorama.glassRowAlphas(look)).map { (f, a) -> f.toFloat() to a.toFloat() }
        } else {
            val cap = look.flatCap.toFloat()
            listOf(0f to cap, FLAT_KNEE to cap * FLAT_KNEE_WEIGHT, 1f to 0f)
        }

    private const val FLAT_KNEE = 0.6f
    private const val FLAT_KNEE_WEIGHT = 0.5f
}

/**
 * Cover Panorama behind the top of a series page: a large softly blurred cover that can zoom and drift on its own. The picture is a small
 * decode stretched (the softening costs nothing), the drift is a transform of it, so no frame is ever baked. It fades in as the page
 * opens, fades out as the page scrolls (`scrolled` is read while drawing), and stands still while the page is out of view, the app is in
 * the background, or reduced motion is on. In Liquid Glass it is a banner that fades into the page under a black veil; in Normal it is the
 * cover weighed over the page color along the top.
 */
@Composable
internal fun SeriesPanoramaLayer(
    panorama: SeriesPanorama,
    topInset: Dp,
    scrolled: () -> Float,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    val glass = theme.isGlass
    val context = LocalContext.current
    val density = LocalDensity.current
    val look = panorama.look
    BoxWithConstraints(modifier = modifier.fillMaxSize().clipToBounds()) {
        val bannerDp = PanoramaRecipes.bannerHeightDp(glass, maxHeight.value.toDouble(), topInset.value.toDouble()).dp
        val bannerPx = with(density) { bannerDp.toPx() }
        val widthPx = with(density) { maxWidth.toPx() }
        val sigmaDp = CoverPanorama.sigmaPx(look, maxWidth.value.toDouble())
        val decodeWidth = BannerRecipes.decodeWidthPx(sigmaDp)
        val request =
            remember(panorama.cover, decodeWidth) {
                ImageRequest
                    .Builder(context)
                    .data(panorama.cover)
                    .size(decodeWidth, decodeWidth * ASPECT)
                    .build()
            }
        var loaded by remember(request) { mutableStateOf(false) }
        val fade by animateFloatAsState(
            targetValue = if (loaded) 1f else 0f,
            animationSpec = tween(PanoramaRecipes.FADE_MILLIS, easing = FastOutSlowInEasing),
            label = "panorama fade",
        )
        // The page's own scroll takes the cover away; below a hair of it the drift is not worth its steps.
        val shown by remember(bannerPx) {
            derivedStateOf {
                fade *
                    CoverPanorama.scrollAlpha(scrolled().toDouble(), bannerPx.toDouble()).toFloat()
            }
        }
        var visible by remember { mutableStateOf(true) }
        LaunchedEffect(Unit) { snapshotFlow { shown }.collect { visible = CoverPanorama.visible(it.toDouble(), visible) } }

        val resumed by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
        val reduceMotion = rememberReduceMotion()
        val moving = panorama.motion && !reduceMotion && resumed.isAtLeast(Lifecycle.State.RESUMED) && visible && loaded
        var seconds by remember { mutableDoubleStateOf(0.0) }
        LaunchedEffect(moving, panorama.speed) {
            if (!moving) return@LaunchedEffect
            val from = seconds
            val mark = TimeSource.Monotonic.markNow()
            while (true) {
                delay(PanoramaRecipes.STEP_MILLIS)
                seconds = from + mark.elapsedNow().toDouble(DurationUnit.SECONDS)
            }
        }

        val stops = remember(glass, look) { PanoramaRecipes.maskStops(glass, look) }
        val mask = remember(stops) { Brush.verticalGradient(*stops.map { (at, a) -> at to Color.Black.copy(alpha = a) }.toTypedArray()) }
        val veil = remember(glass, look) { if (glass) Color.Black.copy(alpha = look.glassVeil.toFloat()) else Color.Transparent }
        val saturation = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(CoverPanorama.SATURATION.toFloat()) }) }
        AsyncImage(
            model = request,
            contentDescription = null,
            modifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(bannerDp)
                    .clipToBounds()
                    .graphicsLayer {
                        translationY = -scrolled()
                        alpha = shown
                        compositingStrategy = CompositingStrategy.Offscreen
                    }.drawWithContent {
                        drawContent()
                        if (veil != Color.Transparent) drawRect(veil)
                        drawRect(mask, blendMode = BlendMode.DstIn)
                    }.graphicsLayer {
                        val pose =
                            if (panorama.motion) {
                                CoverPanorama.pose(
                                    seconds,
                                    panorama.speed.rate,
                                    panorama.seed,
                                )
                            } else {
                                CoverPanorama.STILL
                            }
                        scaleX = pose.scale.toFloat()
                        scaleY = pose.scale.toFloat()
                        transformOrigin = TransformOrigin(0.5f, CoverPanorama.VERTICAL_BIAS.toFloat())
                        translationX = (-PanoramaRecipes.panShareX(pose.scale) * pose.panX * widthPx).toFloat()
                        translationY = (-PanoramaRecipes.panShareY(pose.scale) * pose.panY * bannerPx).toFloat()
                    },
            alignment = BiasAlignment(0f, PanoramaRecipes.VERTICAL_BIAS),
            contentScale = ContentScale.Crop,
            colorFilter = saturation,
            filterQuality = FilterQuality.High,
            onSuccess = { loaded = true },
        )
    }
}

private const val ASPECT = 2
