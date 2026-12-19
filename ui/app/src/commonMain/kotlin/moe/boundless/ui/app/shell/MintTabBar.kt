package moe.boundless.ui.app.shell

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.NavBarStyle
import moe.boundless.core.model.navigation.TabPairs
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.nav_browse
import moe.boundless.ui.app.resources.nav_community
import moe.boundless.ui.app.resources.nav_history
import moe.boundless.ui.app.resources.nav_library
import moe.boundless.ui.app.resources.nav_more
import moe.boundless.ui.app.resources.nav_search
import moe.boundless.ui.app.resources.nav_stats
import moe.boundless.ui.app.resources.nav_upcoming
import moe.boundless.ui.app.resources.nav_updates
import moe.boundless.ui.mint.MintBarItem
import moe.boundless.ui.mint.MintGlyph
import moe.boundless.ui.mint.MintGlyphs
import moe.boundless.ui.mint.MintNavBar
import moe.boundless.ui.mint.MintNavStyle
import moe.boundless.ui.mint.rememberDoubleTapSelect
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The Mint look of [this], or null for the platform's glass bar. */
public fun NavBarStyle.mint(): MintNavStyle? = MintNavStyle.entries.firstOrNull { it.name == name }

/** The tab's Mint mark. */
public fun AppTab.mintGlyph(): ImageVector =
    when (this) {
        AppTab.Library -> MintGlyphs.Library
        AppTab.Browse -> MintGlyphs.Browse
        AppTab.Search -> MintGlyphs.Search
        AppTab.History -> MintGlyphs.History
        AppTab.More -> MintGlyphs.More
        AppTab.Updates -> MintGlyphs.Updates
        AppTab.Upcoming -> MintGlyphs.Upcoming
        AppTab.Stats -> MintGlyphs.Stats
        AppTab.Community -> MintGlyphs.Community
    }

internal fun AppTab.label(): StringResource =
    when (this) {
        AppTab.Library -> Res.string.nav_library
        AppTab.Browse -> Res.string.nav_browse
        AppTab.Search -> Res.string.nav_search
        AppTab.History -> Res.string.nav_history
        AppTab.More -> Res.string.nav_more
        AppTab.Updates -> Res.string.nav_updates
        AppTab.Upcoming -> Res.string.nav_upcoming
        AppTab.Stats -> Res.string.nav_stats
        AppTab.Community -> Res.string.nav_community
    }

/** The tabs as Mint bar items, keyed by their stored names. */
@Composable
public fun mintBarItems(tabs: List<AppTab>): List<MintBarItem> =
    tabs.map { tab -> MintBarItem(tab.storedName, stringResource(tab.label()), icon = { tint -> MintGlyph(tab.mintGlyph(), tint) }) }

/**
 * The bar's items for double tap pairs: one per [bar] slot, keyed by the slot's stored name. A slot with a partner always has its dot on, and draws
 * the partner while the partner is [front]; every other slot draws its own tab.
 */
@Composable
public fun mintPairedItems(
    bar: List<AppTab>,
    front: AppTab,
    pairs: Map<AppTab, AppTab>,
): List<MintBarItem> =
    bar.map { slot ->
        val shown = TabPairs.shownTab(slot, front, pairs)
        MintBarItem(slot.storedName, stringResource(shown.label()), dot = slot in pairs, icon = { tint ->
            MintGlyph(shown.mintGlyph(), tint)
        })
    }

/**
 * The phone's Mint tab bar with double tap pairs. A tap opens the slot's own tab at once; a second tap on the same slot within
 * [moe.boundless.core.model.navigation.TabPairs.WINDOW_MS] opens its partner. The slot of the tab in front is the selected one.
 * [onSelect] gets the tab to open for each tap.
 */
@Composable
public fun MintPairedNavBar(
    style: MintNavStyle,
    bar: List<AppTab>,
    front: AppTab,
    pairs: Map<AppTab, AppTab>,
    onSelect: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
    inset: Dp = 0.dp,
) {
    val items = mintPairedItems(bar, front, pairs)
    val current = (TabPairs.slotOf(front, bar, pairs) ?: front).storedName
    val tap =
        rememberDoubleTapSelect { key, double ->
            AppTab.ofStoredName(key)?.takeIf { it in bar }?.let { onSelect(TabPairs.target(it, double, pairs)) }
        }
    MintNavBar(style, items, current, tap, modifier, inset)
}
