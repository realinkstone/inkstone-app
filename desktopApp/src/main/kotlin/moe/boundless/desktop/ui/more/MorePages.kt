package moe.boundless.desktop.ui.more

import androidx.compose.runtime.Composable
import moe.boundless.desktop.ui.cards.CardBadgesScreen
import moe.boundless.desktop.ui.cards.LibraryCardsScreen
import moe.boundless.desktop.ui.nav.MoreRoute
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.navsettings.NavigationSettingsScreen
import moe.boundless.desktop.ui.seriespage.SeriesPageSettingsScreen

/** The pages of the More hub's own area: the settings pages that are not data pages, and the Settings search. */
internal object MorePages {
    /** The routes this area draws. */
    val routes: Set<Route> =
        setOf(
            MoreRoute.Appearance,
            MoreRoute.About,
            MoreRoute.Advanced,
            MoreRoute.Language,
            Route.NavigationSettings,
            Route.LibraryCards,
            Route.CardBadges,
            Route.SeriesPage,
            Route.SettingsSearch,
        )

    /** The screen of [route], one of [routes]. */
    @Composable
    fun Page(route: Route) {
        when (route) {
            MoreRoute.Appearance -> AppearanceScreen()
            MoreRoute.About -> AboutScreen()
            MoreRoute.Advanced -> AdvancedScreen()
            MoreRoute.Language -> LanguageScreen()
            Route.NavigationSettings -> NavigationSettingsScreen()
            Route.LibraryCards -> LibraryCardsScreen()
            Route.CardBadges -> CardBadgesScreen()
            Route.SeriesPage -> SeriesPageSettingsScreen()
            Route.SettingsSearch -> SettingsSearchScreen()
            else -> Unit
        }
    }
}
