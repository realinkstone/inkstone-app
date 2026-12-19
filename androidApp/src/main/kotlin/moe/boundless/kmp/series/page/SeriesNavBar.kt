package moe.boundless.kmp.series.page

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.feature.series.SeriesLibraryState
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.kmp.series.SeriesTags
import moe.boundless.kmp.ui.panel.SideInsets
import moe.boundless.kmp.ui.panel.bleedSides
import moe.boundless.kmp.ui.panel.fadingBarBackdrop
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** The height of the bar under the status bar: the stock small bar. */
internal val NavBarHeight: Dp = 64.dp

/** How far above its bottom edge the bar starts to ease out, so its buttons always sit on the full color. */
private val BarPlateau: Dp = 8.dp

/** What the bar over the hero does: back, the heart and the overflow menu. One instance serves the page. */
@Immutable
internal class NavActions(
    val heart: HeartModel,
    val menu: SeriesMenuModel,
    val onBack: () -> Unit,
    val onToggleLibrary: () -> Unit,
    val onMenuAction: (SeriesMenuAction) -> Unit,
)

/**
 * The native top bar over the backdrop: a clear container with the buttons on their discs. It turns into the page color as the
 * list scrolls under it ([solid] is read while drawing, so a scroll never recomposes it), because the list is cut off under
 * the bar. The color runs on past the bar and eases out, so the bar ends in a fade and never in a straight line. The bar sits
 * [topInset] down, below the status bar, and the status bar area takes the same color.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SeriesNavBar(
    actions: NavActions,
    topInset: Dp,
    solid: () -> Float,
    modifier: Modifier = Modifier,
    sides: SideInsets = SideInsets.None,
) {
    val page = MaterialTheme.panel.background
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .bleedSides(sides)
                .fadingBarBackdrop(color = page, plateau = BarPlateau, alpha = solid)
                .padding(start = sides.start, top = topInset, end = sides.end),
    ) {
        TopAppBar(
            title = {},
            navigationIcon = { ScrimBackButton(onClick = actions.onBack, modifier = Modifier.tag(SeriesTags.BACK)) },
            actions = {
                SeriesTopActions(
                    heart = actions.heart,
                    menu = actions.menu,
                    onToggleLibrary = actions.onToggleLibrary,
                    onMenuAction = actions.onMenuAction,
                )
            },
            windowInsets = WindowInsets(0, 0, 0, 0),
            colors =
                TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
                ),
        )
    }
}

internal fun previewNavActions(inLibrary: Boolean = true): NavActions =
    NavActions(
        heart = heartModel(SeriesPhase.Ready, SeriesLibraryState(inLibrary = inLibrary)),
        menu = SeriesMenuModel(visible = true, categoriesEnabled = inLibrary, bulkEnabled = true),
        onBack = {},
        onToggleLibrary = {},
        onMenuAction = {},
    )

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun SeriesNavBarPreview() = PreviewLooks { SeriesNavBar(actions = previewNavActions(), topInset = 0.dp, solid = { 0f }) }

@Preview(name = "Solid, all six looks", showBackground = true)
@Composable
private fun SeriesNavBarSolidPreview() = PreviewLooks { SeriesNavBar(actions = previewNavActions(false), topInset = 24.dp, solid = { 1f }) }
