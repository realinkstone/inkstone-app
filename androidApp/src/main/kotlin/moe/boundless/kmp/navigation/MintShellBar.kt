package moe.boundless.kmp.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.NavBarStyle
import moe.boundless.core.preferences.NavBarStylePreferences
import moe.boundless.kmp.ui.MintHost
import moe.boundless.ui.app.shell.MintPairedNavBar
import moe.boundless.ui.mint.MintBarItem
import moe.boundless.ui.mint.MintGlyph
import moe.boundless.ui.mint.MintGlyphs
import moe.boundless.ui.mint.MintNavStyle
import org.koin.compose.koinInject

/** The Mint look of [this], or null for the platform's glass bar. */
internal fun NavBarStyle.mint(): MintNavStyle? = MintNavStyle.entries.firstOrNull { it.name == name }

/** The stored tab bar look, glass until read. */
@Composable
internal fun rememberNavBarStyle(): State<NavBarStyle> {
    val preferences = koinInject<NavBarStylePreferences>()
    val flow = remember(preferences) { preferences.style }
    return flow.collectAsState(NavBarStyle.Default)
}

/** The tab's Mint mark. */
internal fun AppTab.glyph(): ImageVector =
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

/** The tabs as Mint bar items, keyed by their stored names. */
@Composable
internal fun mintBarItems(tabs: List<AppTab>): List<MintBarItem> =
    tabs.map { tab -> MintBarItem(tab.storedName, stringResource(tab.labelRes()), icon = { tint -> MintGlyph(tab.glyph(), tint) }) }

/** The shell's tab bar in a Mint [style], over [inset] of system bar, with the double tap [pairs] of its tabs. */
@Composable
internal fun MintShellBar(
    style: MintNavStyle,
    tabs: List<AppTab>,
    selected: AppTab,
    onSelect: (AppTab) -> Unit,
    inset: Dp,
    modifier: Modifier = Modifier,
    pairs: Map<AppTab, AppTab> = emptyMap(),
) {
    MintHost { MintPairedNavBar(style, tabs, selected, pairs, onSelect, modifier, inset) }
}
