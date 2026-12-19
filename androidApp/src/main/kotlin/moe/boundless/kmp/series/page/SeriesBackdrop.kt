package moe.boundless.kmp.series.page

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import moe.boundless.core.images.ImageRef
import moe.boundless.kmp.series.accent.CoverAccentSteps
import moe.boundless.kmp.ui.panel.AmbientBackdrop
import moe.boundless.kmp.ui.panel.FadingEdges
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel
import kotlin.math.min

/**
 * The cover behind the hero (design 7.3): scaled to the width and [BackdropRecipes.HEIGHT_DP] tall below the top inset, softened,
 * and fading into the page. The softening is a small decode drawn stretched with a smooth filter, which is the blur and costs no
 * effect; it is on the picture only, never over glass. The picture, its scrim and the fade are one layer, so the fade never
 * reaches the page behind it. [scrolled] says how far the page has moved the backdrop up, read while drawing.
 */
@Composable
internal fun SeriesBackdrop(
    cover: ImageRef?,
    topInset: Dp,
    scrolled: () -> Float,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    val coverAccent =
        theme.look.accent.id
            .startsWith(CoverAccentSteps.ID_PREFIX)
    val spec =
        remember(theme, coverAccent) {
            BackdropRecipes.spec(theme.isGlass, theme.look.surface.background, theme.look.accent.tint, coverAccent)
        }
    val height = topInset + BackdropRecipes.HEIGHT_DP.dp
    val context = LocalContext.current
    BoxWithConstraints(modifier = modifier.fillMaxWidth().height(height)) {
        val widthPx = with(LocalDensity.current) { maxWidth.roundToPx() }
        val request =
            remember(cover, widthPx) {
                cover?.let {
                    ImageRequest
                        .Builder(context)
                        .data(it)
                        .size(BackdropRecipes.decodePx(widthPx))
                        .build()
                }
            }
        // The scrim and the fade belong to a picture: before it arrives nothing is drawn, so no tint flashes over the page.
        val loaded = remember(request) { mutableStateOf(false) }
        val inspecting = LocalInspectionMode.current
        val layer =
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = -scrolled()
                    compositingStrategy = CompositingStrategy.Offscreen
                }.drawWithCache {
                    val scrim = Color(spec.scrim)
                    val dark = if (spec.darkBottom == 0) null else darkening(spec, size.height)
                    val top = topScrim(spec, topInset)
                    val fade = fadeOut(spec.fadeFrom)
                    onDrawWithContent {
                        drawContent()
                        if (loaded.value || inspecting) {
                            drawRect(scrim)
                            if (dark != null) drawRect(dark)
                            drawRect(top.brush, size = Size(size.width, min(top.height, size.height)))
                            drawRect(fade, blendMode = BlendMode.DstIn)
                        }
                    }
                }
        if (request == null) {
            // A hidden or missing cover draws nothing: the page shows through.
            return@BoxWithConstraints
        }
        if (inspecting) {
            // A preview loads nothing, so the accent stands in for the picture.
            Box(layer.background(Brush.linearGradient(theme.accent.brand)))
        } else {
            AsyncImage(
                model = request,
                contentDescription = null,
                modifier = layer,
                alignment = Alignment.TopCenter,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                onSuccess = { loaded.value = true },
            )
        }
    }
}

// The page color over the top of the picture, held through the status bar and the top half of the bar and eased out below it.
private class TopScrim(
    val brush: Brush,
    val height: Float,
)

private fun CacheDrawScope.topScrim(
    spec: BackdropSpec,
    topInset: Dp,
): TopScrim {
    val height = (topInset + NavBarHeight + BackdropRecipes.TOP_SCRIM_BELOW_BAR_DP.dp).toPx()
    val hold = (topInset + NavBarHeight / 2).toPx() / height
    val base = Color(spec.topScrim)
    val stops = FadingEdges.stops(1f).map { (at, _) -> at to base.copy(alpha = base.alpha * BackdropRecipes.topScrimShare(at, hold)) }
    return TopScrim(Brush.verticalGradient(*stops.toTypedArray(), startY = 0f, endY = height), height)
}

private fun darkening(
    spec: BackdropSpec,
    height: Float,
): Brush =
    Brush.verticalGradient(
        0f to Color.Transparent,
        spec.darkFrom to Color.Transparent,
        1f to Color(spec.darkBottom),
        startY = 0f,
        endY = height,
    )

// Opaque down to the fade line, then to nothing: DstIn keeps the picture where this is opaque.
private fun fadeOut(from: Float): Brush =
    Brush.verticalGradient(
        0f to Color.Black,
        from to Color.Black,
        1f to Color.Transparent,
    )

/** The backdrop and the page it sits on, for the previews: a stand-in fills where the picture would be. */
@Preview(name = "All six looks", showBackground = true)
@Composable
private fun SeriesBackdropPreview() =
    PreviewLooks {
        Box(Modifier.fillMaxWidth().height(380.dp)) {
            AmbientBackdrop(Modifier.fillMaxSize())
            SeriesBackdrop(cover = ImageRef(url = "https://example.com/cover.jpg"), topInset = 24.dp, scrolled = { 0f })
        }
    }
