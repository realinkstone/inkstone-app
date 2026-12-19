package moe.boundless.desktop.ui.security

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.desktop.platform.ExternalLinks
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.MintPushed
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.nav.rememberShowTab
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.feature.tracking.screen.TrackerLibraryEvent
import moe.boundless.feature.tracking.screen.TrackerLibraryViewModel
import moe.boundless.feature.tracking.screen.TrackingEvent
import moe.boundless.feature.tracking.screen.TrackingViewModel
import moe.boundless.ui.app.settings.pages.TrackingScreen
import moe.boundless.ui.app.tracking.TrackerLibraryScreen
import org.koin.core.parameter.parametersOf

/** The Tracking page: connects the shared holder to the Mint Tracking. Most trackers sign in through the system browser. */
@Composable
internal fun TrackingScreen() {
    val holder = rememberHolder<TrackingViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: TrackingEvent -> holder.onEvent(event) } }
    val navigator = LocalNavigator.current
    val notices = LocalNotices.current
    MintPushed { padding, animate ->
        TrackingScreen(
            state = state,
            onEvent = send,
            openUrl = { url ->
                if (!ExternalLinks.browse(url)) {
                    notices("Could not open the browser. Open $url yourself.")
                    send(TrackingEvent.CancelConnecting)
                }
            },
            openAccount = { navigator.push(Route.AccountSync) },
            openLibrary = { navigator.push(Route.TrackerLibrary(it.storedName)) },
            onBack = { navigator.pop() },
            contentPadding = padding,
            animate = animate,
        )
    }
}

/** The Tracker Library page of one tracker: the reader's whole list there, as the Mint screen every platform shares. */
@Composable
internal fun TrackerLibraryScreen(route: Route.TrackerLibrary) {
    val tracker = TrackerId.of(route.tracker)
    val navigator = LocalNavigator.current
    if (tracker == null) {
        LaunchedEffect(route) { navigator.pop() }
        return
    }
    val holder = rememberHolder<TrackerLibraryViewModel>(key = "tracker-library-${tracker.storedName}") { parametersOf(tracker) }
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: TrackerLibraryEvent -> holder.onEvent(event) } }
    val showTab = rememberShowTab()
    MintPushed { padding, animate ->
        TrackerLibraryScreen(
            state = state,
            onEvent = send,
            onBack = { navigator.pop() },
            onOpenSeries = { navigator.push(Route.Series(it.sourceId, it.mangaId)) },
            onShowSearch = { showTab(AppTab.Search) },
            contentPadding = padding,
            animate = animate,
        )
    }
}
