package moe.boundless.ui.app.browse

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.feature.browse.BrowsePill
import moe.boundless.ui.mint.Entrances
import moe.boundless.ui.mint.FittedHeadline
import moe.boundless.ui.mint.LocalCompactTops
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MonoTabs

/**
 * What a page of Browse gets from the tab around it: the header to put first in its list (the headline and the tabs), the state of the
 * list so the tab knows how far it has scrolled, and what the page keeps clear of. A source's own page, pushed on its own, gets a frame
 * with a plain headline and no tabs.
 */
@Stable
public class BrowseFrame internal constructor(
    /** The headline and the tabs, as the first item of the page's list. */
    internal val header: @Composable () -> Unit,
    /** The state of the page's lazy grid: the tab reads the place in it. */
    public val gridState: LazyGridState,
    /** The room the last row keeps above the bar at the foot of the app. */
    internal val bottomInset: Dp,
    /** The entrances this page has played, so a row that scrolls back in does not rise a second time. */
    internal val entrances: Entrances,
    /** False for tests and reduced motion. */
    internal val animate: Boolean,
)

/** The key and content type of the item that holds the header. A lazy grid throws on a repeated key, and no title key is an Int. */
internal const val HEADER_KEY: Int = -3
internal const val HEADER_CONTENT_TYPE = "header"

/** The headline of Browse, or of a source's page, with the tabs under it when there are some. */
@Composable
internal fun BrowseHeader(
    headline: String,
    tabs: List<BrowsePill>,
    selected: BrowsePill,
    label: (BrowsePill) -> String,
    onSelect: (BrowsePill) -> Unit,
    animate: Boolean,
    modifier: Modifier = Modifier,
    onHeadlineSize: (Int) -> Unit = {},
    tabsScroll: ScrollState? = null,
) {
    val compact = LocalCompactTops.current
    Column(modifier.fillMaxWidth()) {
        if (compact) {
            Spacer(Modifier.height(4.dp))
        } else {
            FittedHeadline(
                text = headline,
                modifier =
                    Modifier
                        .padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter, top = 4.dp)
                        .onSizeChanged { onHeadlineSize(it.height) },
                largest = BrowseRecipes.HEADLINE_LARGEST_SP.sp,
                animate = animate,
            )
        }
        if (tabs.size > 1) {
            Spacer(Modifier.height(if (compact) 6.dp else 18.dp))
            BrowseTabRow(tabs, selected, label, onSelect, Modifier.testTag(BrowseTags.TABS), tabsScroll)
        }
    }
}

/** The tabs: mono text on one line that scrolls sideways, the chosen one in bone with the accent under it. */
@Composable
internal fun BrowseTabRow(
    tabs: List<BrowsePill>,
    selected: BrowsePill,
    label: (BrowsePill) -> String,
    onSelect: (BrowsePill) -> Unit,
    modifier: Modifier = Modifier,
    scrollState: ScrollState? = null,
) {
    MonoTabs(
        options = tabs,
        selected = selected,
        label = label,
        onSelect = onSelect,
        modifier = modifier.padding(horizontal = MintMetrics.Gutter),
        scrollable = true,
        tabModifier = { pill -> Modifier.testTag(BrowseTags.tab(BrowseTabs.key(pill))) },
        scrollState = scrollState,
    )
}
