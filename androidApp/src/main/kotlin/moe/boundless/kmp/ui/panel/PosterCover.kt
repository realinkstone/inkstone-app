package moe.boundless.kmp.ui.panel

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.PanelRadii
import moe.boundless.kmp.navigation.coverFlightSource
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** The numbers of a poster cover (`poster_card.dart`). Pure, so a test pins them. */
internal object PosterCovers {
    /** A cover is 2 wide to 3 tall. */
    const val ASPECT = 2f / 3f

    /** The hairline rim around the art. */
    const val RIM_DP = 1f

    /** The rim ink on a dark surface: white at 13 percent. */
    const val RIM_ALPHA_DARK = 0.13

    /** The rim ink on a light surface: black at 8 percent. */
    const val RIM_ALPHA_LIGHT = 0.08

    /** The tint scrim over a chosen cover. */
    const val SELECTION_SCRIM_ALPHA = 0.35

    /** The ring around a chosen cover in Liquid Glass. */
    const val SELECTION_RING_DP = 2f

    /** The corner radius: the tile radius in Normal, 16 in Liquid Glass. */
    fun radiusDp(liquidGlass: Boolean): Double = if (liquidGlass) PanelRadii.COVER_GLASS else PanelRadii.TILE

    /** The rim color for a surface that is [dark] or not. */
    fun rimColor(dark: Boolean): Int = Argb.withAlpha(if (dark) Argb.WHITE else Argb.BLACK, if (dark) RIM_ALPHA_DARK else RIM_ALPHA_LIGHT)

    /** The scrim over a chosen cover: the accent [tint] at 35 percent. */
    fun scrimColor(tint: Int): Int = Argb.withAlpha(tint, SELECTION_SCRIM_ALPHA)

    /** Whether a chosen cover also draws the tint ring: Liquid Glass only. */
    fun hasRing(
        liquidGlass: Boolean,
        selected: Boolean,
    ): Boolean = liquidGlass && selected
}

/**
 * The cover of a poster: 2:3, the tile radius (16 in Liquid Glass), a hairline rim of light over the art and no blurred shadow, so
 * a grid of them stays cheap. [image] is the opaque art; the cover is filled with the card color while it loads. A [selected] cover
 * gets a tint scrim, and a tint ring in Liquid Glass. [overlay] is drawn above all of it for the badges and the progress bar. The
 * cover keeps no glass: it is a lazy grid cell.
 */
@Composable
internal fun PosterCover(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    flightKey: String? = null,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
    image: @Composable BoxScope.() -> Unit,
) {
    val theme = MaterialTheme.panel
    val shape = theme.shapes.cover
    val rim = remember(theme) { Color(PosterCovers.rimColor(theme.isDark)) }
    val scrim = remember(theme) { Color(PosterCovers.scrimColor(theme.look.accent.tint)) }
    Box(
        modifier =
            modifier
                .coverFlightSource(flightKey)
                .aspectRatio(Dimens.coverAspect)
                .clip(shape)
                .background(theme.surfaceSolid),
    ) {
        image()
        Box(Modifier.matchParentSize().border(PosterCovers.RIM_DP.dp, rim, shape))
        if (selected) {
            val ring =
                if (PosterCovers.hasRing(theme.isGlass, selected)) {
                    Modifier.border(PosterCovers.SELECTION_RING_DP.dp, theme.accent.tint, shape)
                } else {
                    Modifier
                }
            Box(Modifier.matchParentSize().background(scrim).then(ring))
        }
        if (overlay != null) overlay()
    }
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun PosterCoverPreview() =
    PreviewLooks {
        val art = Brush.linearGradient(listOf(Color(0xFF3D6FE0), Color(0xFF17AACB)))
        Row(Modifier.padding(24.dp)) {
            PosterCover(modifier = Modifier.width(96.dp)) { Box(Modifier.matchParentSize().background(art)) }
            PosterCover(modifier = Modifier.padding(start = 16.dp).width(112.dp), selected = true) {
                Box(Modifier.matchParentSize().background(art))
            }
        }
    }
