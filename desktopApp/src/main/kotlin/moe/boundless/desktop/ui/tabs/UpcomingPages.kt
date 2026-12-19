package moe.boundless.desktop.ui.tabs

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.feature.library.tabs.UpcomingDestination
import moe.boundless.feature.library.tabs.UpcomingEvent
import moe.boundless.feature.library.tabs.UpcomingViewModel
import moe.boundless.ui.app.community.UpcomingOptions
import moe.boundless.ui.app.community.UpcomingScreen
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * The Upcoming page, as the tab and pushed from More: connects the holder to the Mint Upcoming every platform shares. The pushed page
 * gets the back button; the tab has none.
 */
@Composable
internal fun UpcomingScreen(
    modifier: Modifier = Modifier,
    pushed: Boolean = false,
) {
    val holder = rememberHolder<UpcomingViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: UpcomingEvent -> holder.onEvent(event) } }
    val navigator = LocalNavigator.current
    val active = pushed || navigator.top == null
    DisposableEffect(holder, active) {
        if (active) send(UpcomingEvent.ScreenStarted)
        onDispose { if (active) send(UpcomingEvent.ScreenStopped) }
    }
    LaunchedEffect(state.navRequest?.id) {
        val request = state.navRequest ?: return@LaunchedEffect
        when (val destination = request.destination) {
            is UpcomingDestination.OpenSeries -> navigator.push(Route.Series(destination.series.sourceId, destination.series.mangaId))
            UpcomingDestination.OpenSettings -> navigator.push(Route.UpcomingSettings)
        }
        send(UpcomingEvent.NavHandled(request.id))
    }
    val locale = remember { Locale.getDefault() }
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
            onEvent = send,
            onBack = if (pushed) ({ navigator.pop() }) else null,
            options = options,
            modifier = modifier,
            contentPadding = PaddingValues(top = 28.dp, bottom = 16.dp),
            animate = !LocalReduceMotion.current,
        )
    }
}
