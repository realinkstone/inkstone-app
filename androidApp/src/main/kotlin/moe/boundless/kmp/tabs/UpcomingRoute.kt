package moe.boundless.kmp.tabs

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.library.tabs.UpcomingDestination
import moe.boundless.feature.library.tabs.UpcomingEvent
import moe.boundless.feature.library.tabs.UpcomingViewModel
import moe.boundless.kmp.navigation.clearingTabBar
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.kmp.ui.components.NavRequestEffect
import moe.boundless.ui.app.community.UpcomingOptions
import moe.boundless.ui.app.community.UpcomingScreen
import org.koin.compose.viewmodel.koinViewModel
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

/**
 * The Upcoming tab: when the next chapter of each title is likely to come, by the day. [onBack] is given when the page is pushed over
 * the shell (the Settings row) and null when it is the tab. [onOpenSettings] opens the settings page that decides what is listed.
 */
@Composable
fun UpcomingRoute(
    onOpenSeries: (SeriesRef) -> Unit,
    onOpenSettings: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val viewModel = koinViewModel<UpcomingViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent: (UpcomingEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    ScreenVisibilityEffect(onStart = { onEvent(UpcomingEvent.ScreenStarted) }, onStop = { onEvent(UpcomingEvent.ScreenStopped) })
    NavRequestEffect(
        request = state.navRequest,
        onHandled = { id -> onEvent(UpcomingEvent.NavHandled(id)) },
        perform = { destination ->
            when (destination) {
                is UpcomingDestination.OpenSeries -> onOpenSeries(destination.series)
                UpcomingDestination.OpenSettings -> onOpenSettings()
            }
        },
    )
    val locale = LocalConfiguration.current.locales[0]
    val options =
        remember(locale) {
            UpcomingOptions(
                dayTitle = { epochDay, weekday ->
                    val date = LocalDate.ofEpochDay(epochDay.toLong())
                    val name = DayOfWeek.of(weekday).getDisplayName(TextStyle.SHORT, locale)
                    "$name, ${date.format(DateTimeFormatter.ofPattern("MMM d", locale))}"
                },
                weekdayName = { DayOfWeek.of(it).getDisplayName(TextStyle.FULL, locale) },
            )
        }
    MintHost {
        UpcomingScreen(
            state = state,
            onEvent = onEvent,
            onBack = onBack,
            options = options,
            contentPadding = WindowInsets.safeDrawing.asPaddingValues().let { if (onBack == null) it.clearingTabBar() else it },
            animate = !rememberReduceMotion(),
        )
    }
}
