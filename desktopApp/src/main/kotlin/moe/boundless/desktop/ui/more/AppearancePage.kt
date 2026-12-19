package moe.boundless.desktop.ui.more

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import moe.boundless.core.model.navigation.NavBarStyle
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.feature.settings.appearance.AppearanceEvent
import moe.boundless.feature.settings.appearance.AppearanceViewModel
import moe.boundless.ui.app.settings.MintSettingsLink
import moe.boundless.ui.app.shell.mint
import moe.boundless.ui.mint.MintNavStyle
import moe.boundless.ui.app.settings.AppearanceScreen as MintAppearanceScreen

/**
 * Appearance: the shared Mint page, with the pages that belong to it (the Series Page, the Library Cards and the Card Badges), then
 * the Browse layout, the Merged Catalogue choices and Progressive Blur that only this app has.
 */
@Composable
internal fun AppearanceScreen() {
    val holder = rememberHolder<AppearanceViewModel>()
    val state by holder.state.collectAsState()
    val navigator = LocalNavigator.current
    val send = remember(holder) { { event: AppearanceEvent -> holder.onEvent(event) } }
    val links =
        listOf(
            MintSettingsLink(AppearanceText.SERIES_PAGE, AppearanceText.SERIES_PAGE_NOTE, "appearance_series_page") {
                navigator.push(Route.SeriesPage)
            },
            MintSettingsLink(AppearanceText.LIBRARY_CARDS, AppearanceText.LIBRARY_CARDS_NOTE, "appearance_library_cards") {
                navigator.push(Route.LibraryCards)
            },
            MintSettingsLink(AppearanceText.CARD_BADGES, AppearanceText.CARD_BADGES_NOTE, "appearance_card_badges") {
                navigator.push(Route.CardBadges)
            },
        )
    SettingsMintPage { padding, animate, onBack ->
        MintAppearanceScreen(
            state,
            send,
            onBack,
            offersNavBar = false,
            navBarPicker = {
                SidebarStylePicker(state.navBarStyle.mint() ?: MintNavStyle.Ledger) {
                    send(AppearanceEvent.SetNavBarStyle(NavBarStyle.valueOf(it.name)))
                }
            },
            links = links,
            contentPadding = padding,
            animate = animate,
        ) {
            AppearanceExtras(state, send)
            CatalogueSection(state.settings.catalogue, state.settings.showAllSources, send)
            ProgressiveBlurChoice()
        }
    }
}
