package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.design.BackgroundStyle
import moe.boundless.feature.library.background.BackgroundUiState
import moe.boundless.kmp.series.page.BannerRecipes
import moe.boundless.kmp.ui.theme.panel

/**
 * The artwork behind the app (the Flutter background artwork) and how it is drawn: a cover from the library, softened by a blur,
 * laid over the page at an opacity, with a wash of the page color over it so the glass and the words on it stay readable.
 */
@Immutable
internal data class AppBackground(
    val artwork: ImageRef,
    /** How opaque the artwork is, 0 to 1. */
    val opacity: Float,
    /** How strong the wash over it is, 0 to 1. */
    val overlay: Float,
    /** The blur of the artwork as a Gaussian sigma in dp. The gallery stays clear behind the glass, so it blurs less than the blurred style. */
    val sigma: Double,
) {
    companion object {
        private const val PERCENT = 100f
        private const val GALLERY_BLUR = 0.1
        private const val BLURRED_BLUR = 0.4

        /** What the Background page says now, or null for the plain page: not loaded, a plain style, or no title the rules allow. */
        fun of(state: BackgroundUiState): AppBackground? {
            if (!state.isLoaded || !state.showsArtwork) return null
            val artwork = state.artwork ?: return null
            val share = if (state.style == BackgroundStyle.Gallery) GALLERY_BLUR else BLURRED_BLUR
            return AppBackground(artwork, state.opacity / PERCENT, state.overlay / PERCENT, state.blur * share)
        }

        /** The wash over the artwork at its top and at its foot, as an alpha of the page color. */
        const val WASH_TOP = 0.35f
        const val WASH_BOTTOM = 0.78f
    }
}

/** The artwork behind the app, or null for the plain page. Set once at the root from the Background page's own state. */
internal val LocalAppBackground = staticCompositionLocalOf<AppBackground?> { null }

/**
 * The artwork layer: the page color, the cover filling what it is given and softened, and the wash over it. The softening is a
 * small decode drawn stretched with a smooth filter, which costs no effect and is drawn once per size.
 */
@Composable
internal fun ArtworkBackdrop(
    background: AppBackground,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    val page = remember(theme) { Color(theme.look.surface.background) }
    val context = LocalContext.current
    val width = BannerRecipes.decodeWidthPx(background.sigma)
    val request =
        remember(background.artwork, width) {
            ImageRequest
                .Builder(context)
                .data(background.artwork)
                .size(width, width * ASPECT_TALL)
                .build()
        }
    val wash =
        remember(page, background.overlay) {
            Brush.verticalGradient(
                listOf(
                    page.copy(alpha = AppBackground.WASH_TOP * background.overlay),
                    page.copy(
                        alpha =
                            AppBackground.WASH_BOTTOM * background.overlay,
                    ),
                ),
            )
        }
    Box(
        modifier.clipToBounds().background(page).drawWithContent {
            drawContent()
            drawRect(wash)
        },
    ) {
        if (!LocalInspectionMode.current) {
            AsyncImage(
                model = request,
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

private const val ASPECT_TALL = 2
