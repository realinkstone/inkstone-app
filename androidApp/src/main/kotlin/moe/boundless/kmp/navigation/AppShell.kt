package moe.boundless.kmp.navigation

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import moe.boundless.core.model.navigation.ShellTabs
import moe.boundless.feature.library.background.BackgroundViewModel
import moe.boundless.feature.shell.ShellEvent
import moe.boundless.feature.shell.ShellViewModel
import moe.boundless.kmp.appupdate.UpdateBannerHost
import moe.boundless.kmp.community.GuildLinkRequests
import moe.boundless.kmp.launch.BootSplash
import moe.boundless.kmp.launch.rememberLaunchFlip
import moe.boundless.kmp.settings.tracking.openInBrowserApp
import moe.boundless.kmp.shortcuts.ShortcutPublisher
import moe.boundless.kmp.shortcuts.ShortcutSpecs
import moe.boundless.kmp.ui.panel.AppBackground
import moe.boundless.kmp.ui.panel.LocalAppBackground
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.panel
import org.koin.compose.viewmodel.koinViewModel

/**
 * The app (ADR 0015): one `NavHost` that starts at the tab scaffold, every other page a sibling pushed over it. The `NavHost`
 * composes only the front destination, so what must work whatever is in front lives here: the shell holder, the request effect, the
 * window and Reduce Motion senders, the shortcut publisher and the sidebar's state. What matters only while the tabs show is in
 * [TabsScaffold]. The holder is asked for here, under `setContent`, so the activity owns it and it outlives every pushed page.
 * [keys] carries the hardware keys from the activity to the scaffold.
 */
@Composable
internal fun AppShell(
    keys: ShellKeys,
    modifier: Modifier = Modifier,
) {
    val viewModel = koinViewModel<ShellViewModel>()
    // The artwork the Background page chose, behind every page that draws the app's backdrop. One holder for the shell.
    val background by koinViewModel<BackgroundViewModel>().state.collectAsStateWithLifecycle()
    val appBackground = remember(background) { AppBackground.of(background) }
    val stateHolder = viewModel.state.collectAsStateWithLifecycle()
    val state = stateHolder.value
    val onEvent: (ShellEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val activity = LocalActivity.current
    val navigator = remember(navController) { NavControllerShellNavigator(navController) }
    val sidebar = remember(drawerState, scope) { DrawerSidebarHandle(drawerState, scope) }
    val performer =
        remember(navigator, sidebar, onEvent, activity) {
            ShellRequestPerformer(
                navigator = navigator,
                sidebar = sidebar,
                selectTab = { tab -> onEvent(ShellEvent.SelectTab(tab)) },
                finish = { activity?.finish() },
                openWeb = { url -> activity?.let { openInBrowserApp(it, url) } },
            )
        }
    val actions = remember(navigator, performer) { TabsActions(navigator, performer) }

    FrameRateEffect(selected = state.selected, navController = navController)

    ShellRequestEffect(request = state.navRequest, performer = performer, onHandled = { id -> onEvent(ShellEvent.NavHandled(id)) })

    // The window in dp, on the first layout and on every change. A fold counts, and so does a pushed page in front.
    val window = LocalWindowInfo.current.containerDpSize
    LaunchedEffect(window) {
        onEvent(ShellEvent.WindowResized(window.width.value.toDouble(), window.height.value.toDouble()))
    }
    val reduceMotion = rememberReduceMotion()
    LaunchedEffect(reduceMotion) { onEvent(ShellEvent.ReduceMotionChanged(reduceMotion)) }

    // A window that can no longer slide the sidebar over puts it away at once, as the Flutter shell resets its drawer.
    val canSummon = state.chrome.canSummonSidebar
    LaunchedEffect(canSummon) { if (!canSummon) sidebar.snapClosed() }

    // The shortcuts follow the layout, also while the Navigation page, a pushed page, is the one changing it.
    val appContext = LocalContext.current.applicationContext
    val shortcutTabs = remember(state.layout) { ShellTabs.shortcutTabs(state.layout) }
    LaunchedEffect(state.isLoaded, shortcutTabs) {
        if (state.isLoaded) ShortcutPublisher.publish(appContext, ShortcutSpecs.of(shortcutTabs))
    }

    // The launch ledger lights the tabs in turn; Reduce Visual Effects and Reduce Motion hold it still.
    val savedFlip by rememberLaunchFlip()
    val effectsReduced = MaterialTheme.panel.effectsReduced
    BootSplash(
        ready = state.isLoaded,
        tabs = state.tabs,
        animate = savedFlip?.let { it && !effectsReduced },
        reduceMotion = reduceMotion,
        modifier = modifier,
    ) {
        val flights = remember { CoverFlights() }
        val coverFly = MaterialTheme.panel.look.coverFly && !reduceMotion
        // A series page opens from the cover that was tapped, if there is one to open from and Cover Fly Animation is on.
        val flies: (NavBackStackEntry) -> Boolean = { entry ->
            coverFly && entry.seriesFlightKey()?.let { flights.origin(it) != null } == true
        }
        var shellCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .onGloballyPositioned { shellCoordinates = it }
                    .pointerInput(flights) {
                        // The last press, in the window, tells the series page which cover it grows out of. It is only watched, never taken.
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            shellCoordinates?.let { flights.noteTap(it.localToWindow(down.position)) }
                        }
                    },
        ) {
            CompositionLocalProvider(LocalCoverFlights provides flights, LocalAppBackground provides appBackground) {
                NavHost(
                    navController = navController,
                    startDestination = TabsDest,
                    modifier = Modifier.tag(NavigationTags.HOST),
                    enterTransition = {
                        when {
                            targetState.isReader() -> readerEnter(reduceMotion)
                            flies(targetState) -> flightEnter()
                            else -> pushEnter()
                        }
                    },
                    exitTransition = {
                        when {
                            targetState.isReader() -> readerOpenedExit(reduceMotion)
                            flies(targetState) -> ExitTransition.None
                            else -> pushExit()
                        }
                    },
                    popEnterTransition = { if (initialState.isReader()) readerClosedEnter(reduceMotion) else popEnter() },
                    popExitTransition = { if (initialState.isReader()) readerExit(reduceMotion) else popExit() },
                ) {
                    composable<TabsDest> {
                        TabsScaffold(
                            stateHolder = stateHolder,
                            onEvent = onEvent,
                            drawerState = drawerState,
                            actions = actions,
                            keys = keys,
                        )
                    }
                    pushedPages(actions)
                }
            }
            // A guild link waits for the back stack, which exists here, and opens the guild over whatever is in front.
            val guildLink by GuildLinkRequests.pending.collectAsStateWithLifecycle()
            LaunchedEffect(guildLink) {
                val slug = guildLink ?: return@LaunchedEffect
                actions.openGuild(slug)
                GuildLinkRequests.consume(slug)
            }
            // Above the tabs only: a pushed page, the reader above all, never has the notice over it.
            val onTabs =
                navController
                    .currentBackStackEntryAsState()
                    .value
                    ?.destination
                    ?.hasRoute<TabsDest>() == true
            UpdateBannerHost(visible = onTabs, modifier = Modifier.align(Alignment.TopCenter))
        }
    }
}
