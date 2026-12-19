package moe.boundless.kmp.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import moe.boundless.core.model.navigation.SidebarMode
import moe.boundless.feature.shell.ShellEvent
import moe.boundless.feature.shell.ShellNoticeKind
import moe.boundless.feature.shell.ShellUiState
import moe.boundless.kmp.navsettings.rememberCinematicSidebar

/**
 * The tabs (design 12.4), composed only while they are in front: a pushed page replaces them in the `NavHost`, so everything here
 * is gone while one covers them. [SuiteScaffold] draws the shown tabs as a bar or the docked sidebar, and a modal drawer wraps it
 * when the window can slide the sidebar over. Until the layout is read only the background shows, so a custom layout never flashes
 * the stock five tabs.
 */
@Composable
internal fun TabsScaffold(
    stateHolder: State<ShellUiState>,
    onEvent: (ShellEvent) -> Unit,
    drawerState: DrawerState,
    actions: TabsActions,
    keys: ShellKeys,
    modifier: Modifier = Modifier,
) {
    val state = stateHolder.value
    if (!state.isLoaded) {
        Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        return
    }
    val scope = rememberCoroutineScope()
    val chrome = state.chrome
    // Open or opening: the sidebar the Library and History must leave their back handlers off for.
    val sidebarOpen = chrome.canSummonSidebar && drawerState.targetValue == DrawerValue.Open

    // The root back guard (design 12.6). It is registered before the tab bodies, so the Library's own handler, added inside them,
    // runs first while the sidebar is closed.
    BackHandler(enabled = scaffoldEnabled(sidebarOpen, state.layout.confirmExit)) { onEvent(ShellEvent.BackPressed(sidebarOpen)) }

    val sidebarMode = rememberUpdatedState(chrome.sidebar)
    val sidebarIsOpen = rememberUpdatedState(sidebarOpen)
    LaunchedEffect(keys) {
        keys.events.collect { key ->
            when (reactionTo(key, sidebarMode.value, sidebarIsOpen.value)) {
                KeyReaction.OpenSidebar -> launch { drawerState.open() }
                KeyReaction.CloseSidebar -> launch { drawerState.close() }
                KeyReaction.CollapseSidebar -> onEvent(ShellEvent.CollapseSidebar)
                KeyReaction.None -> Unit
            }
        }
    }

    // The reader summoned the sidebar: the launch hint can stop for good.
    LaunchedEffect(sidebarOpen, state.sidebarSummonLearned) {
        if (sidebarOpen && !state.sidebarSummonLearned) onEvent(ShellEvent.SidebarSummoned)
    }

    val snackbars = remember { SnackbarHostState() }
    ShellNoticeEffect(
        notice = state.notice,
        hostState = snackbars,
        onShown = { id -> onEvent(ShellEvent.NoticeShown(id)) },
        onOpenNavigationSettings = actions::openNavigationSettings,
    )

    // The edge hint runs at launch until the reader has summoned the sidebar once, and again after the docked sidebar is collapsed.
    // Both counters are saved with the entry, so a return from a pushed page does not replay a hint that has run.
    var hintTrigger by rememberSaveable { mutableIntStateOf(0) }
    var hintPlayed by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(chrome.canSummonSidebar, state.sidebarSummonLearned) {
        if (chrome.canSummonSidebar && !state.sidebarSummonLearned && hintTrigger == 0) hintTrigger = 1
    }
    LaunchedEffect(state.notice?.id) {
        if (state.notice?.kind == ShellNoticeKind.SidebarHidden) hintTrigger += 1
    }

    // Hide on scroll: the tracker decides, the suite scaffold animates the bar, and the Continue button follows it down.
    val tracker = remember { BarScrollTracker() }
    var barHidden by remember { mutableStateOf(false) }
    val hidesOnScroll = rememberUpdatedState(chrome.barHidesOnScroll)
    val barConnection =
        remember(tracker) {
            BarScrollConnection(tracker = tracker, active = { hidesOnScroll.value }, onMove = { move -> barHidden = move == BarMove.Hide })
        }
    LaunchedEffect(state.selected, chrome.barHidesOnScroll) {
        if (tracker.reset() != null) barHidden = false
    }

    val cinematicSidebar = rememberCinematicSidebar()
    val inputs =
        SuiteInputs(
            tabs = state.tabs,
            selected = state.selected,
            suiteType = suiteTypeFor(chrome, cinematic = cinematicSidebar.on),
            docked = chrome.sidebar == SidebarMode.Docked,
            canSummon = chrome.canSummonSidebar,
            sidebarOpen = sidebarOpen,
            barHidden = barHidden,
            continueButton = state.continueButton.takeIf { chrome.showsContinueButton },
            hintTrigger = hintTrigger,
            hintPlayed = hintPlayed,
            pairs = state.pairs,
        )
    val callbacks =
        remember(onEvent, drawerState, scope) {
            SuiteCallbacks(
                // A tap is counted, so a second tap on Library or Updates checks the library. The bar and a docked sidebar both send it.
                onSelect = { tab -> onEvent(ShellEvent.TabTapped(tab)) },
                onSummon = { scope.launch { drawerState.open() } },
                onCollapse = { onEvent(ShellEvent.CollapseSidebar) },
                onContinue = { onEvent(ShellEvent.ContinueReading) },
                onHintPlayed = { played -> hintPlayed = played },
            )
        }
    // The same suite either way: the movable content keeps the tab's state when a fold adds or removes the drawer around it.
    val suite =
        remember(onEvent, actions, snackbars, barConnection, callbacks) {
            movableContentOf<SuiteInputs> { suiteInputs ->
                SuiteScaffold(
                    inputs = suiteInputs,
                    snackbars = snackbars,
                    barConnection = barConnection,
                    callbacks = callbacks,
                    actions = actions,
                    onEvent = onEvent,
                )
            }
        }
    Box(modifier = modifier.fillMaxSize()) {
        if (chrome.canSummonSidebar) {
            ModalNavigationDrawer(
                drawerContent = {
                    SidebarSheet(
                        tabs = state.tabs,
                        selected = state.selected,
                        onSelect = { tab ->
                            onEvent(ShellEvent.SelectTab(tab))
                            scope.launch { drawerState.close() }
                        },
                        onPin = { onEvent(ShellEvent.PinSidebar) },
                    )
                },
                drawerState = drawerState,
                // The edge strip opens it, and once it is out a drag closes it. A drag from anywhere would fight the pages' swipes.
                gesturesEnabled = drawerState.currentValue == DrawerValue.Open || sidebarOpen,
            ) {
                suite(inputs)
            }
        } else {
            suite(inputs)
        }
    }
}
