package moe.boundless.kmp.navigation

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import moe.boundless.core.model.FrameRateArea
import moe.boundless.core.model.FrameRateSettings
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.preferences.FrameRatePreferences
import moe.boundless.kmp.HighRefreshRate
import org.koin.compose.koinInject

/** The part of the app a screen belongs to, for its frame rate: a title's page, the reader, a tab, or the pages of Settings. */
internal fun frameRateAreaOf(
    selected: AppTab,
    onTitle: Boolean,
    onReader: Boolean,
    pushedElsewhere: Boolean,
): FrameRateArea =
    when {
        onReader -> {
            FrameRateArea.Reader
        }

        onTitle -> {
            FrameRateArea.Series
        }

        pushedElsewhere -> {
            FrameRateArea.Settings
        }

        else -> {
            when (selected) {
                AppTab.Library -> FrameRateArea.Library
                AppTab.Browse -> FrameRateArea.Browse
                AppTab.Search -> FrameRateArea.Search
                AppTab.History -> FrameRateArea.History
                AppTab.Updates, AppTab.Upcoming -> FrameRateArea.Library
                AppTab.More, AppTab.Stats, AppTab.Community -> FrameRateArea.Settings
            }
        }
    }

/**
 * Keeps the display at the rate the reader chose for the screen in front: it follows the tab, a title's page, the reader and the pages
 * of Settings, and asks the display again whenever the screen or the choice changes. Unlocked (the default) is the panel's top rate.
 */
@Composable
internal fun FrameRateEffect(
    selected: AppTab,
    navController: NavHostController,
) {
    val activity = LocalActivity.current ?: return
    val preferences = koinInject<FrameRatePreferences>()
    val settings by preferences.settings.collectAsStateWithLifecycle(initialValue = FrameRateSettings())
    val entry by navController.currentBackStackEntryAsState()
    val destination = entry?.destination
    val area =
        frameRateAreaOf(
            selected = selected,
            onTitle = destination?.hasRoute<SeriesDest>() == true,
            onReader = destination?.hasRoute<ReaderDest>() == true,
            pushedElsewhere =
                destination != null && !destination.hasRoute<TabsDest>() && destination.route != null &&
                    destination.hasRoute<SeriesDest>().not() && destination.hasRoute<ReaderDest>().not(),
        )
    val choice = settings.choiceFor(area)
    val rates = remember(activity) { HighRefreshRate.rates(activity) }
    LaunchedEffect(choice, rates) { HighRefreshRate.apply(activity, FrameRateSettings.targetFor(choice, rates)) }
}
