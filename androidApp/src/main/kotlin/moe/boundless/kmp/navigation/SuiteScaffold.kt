package moe.boundless.kmp.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.adaptive.navigationsuite.rememberNavigationSuiteScaffoldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.feature.shell.ContinueButton
import moe.boundless.feature.shell.ShellEvent
import moe.boundless.kmp.ui.tag
import moe.boundless.ui.mint.footprintDp

/** What the suite scaffold draws, gathered into one value so the movable content that holds it has a single parameter. */
@Immutable
internal data class SuiteInputs(
    val tabs: List<AppTab>,
    val selected: AppTab,
    val suiteType: NavigationSuiteType,
    val docked: Boolean,
    val canSummon: Boolean,
    val sidebarOpen: Boolean,
    val barHidden: Boolean,
    val continueButton: ContinueButton?,
    val hintTrigger: Int,
    val hintPlayed: Int,
    val pairs: Map<AppTab, AppTab> = emptyMap(),
)

/** What the suite scaffold can ask for. Built once per scaffold, so a draw never allocates them. */
@Immutable
internal class SuiteCallbacks(
    val onSelect: (AppTab) -> Unit,
    val onSummon: () -> Unit,
    val onCollapse: () -> Unit,
    val onContinue: () -> Unit,
    val onHintPlayed: (Int) -> Unit,
)

/**
 * The bar or the docked sidebar around the tab in front (design 12.4): a Material 3 suite scaffold whose type follows the chrome
 * rule, the Continue Reading button and the shell's snackbars over the page, the inward drag from the leading edge, and the hint
 * that tells the reader the drag is there. [barConnection] watches the scrolls under it to hide the bar.
 */
@Composable
internal fun SuiteScaffold(
    inputs: SuiteInputs,
    snackbars: SnackbarHostState,
    barConnection: BarScrollConnection,
    callbacks: SuiteCallbacks,
    actions: TabsActions,
    onEvent: (ShellEvent) -> Unit,
) {
    val scaffoldState = rememberNavigationSuiteScaffoldState()
    LaunchedEffect(inputs.barHidden) { if (inputs.barHidden) scaffoldState.hide() else scaffoldState.show() }
    val page: @Composable () -> Unit = {
        Box(modifier = Modifier.fillMaxSize().nestedScroll(barConnection)) {
            TabBodies(selected = inputs.selected, sidebarOpen = inputs.sidebarOpen, actions = actions, onEvent = onEvent)
        }
    }
    Box(modifier = Modifier.fillMaxSize().summonFromEdge(enabled = inputs.canSummon, onSummon = callbacks.onSummon)) {
        if (inputs.suiteType == NavigationSuiteType.NavigationBar) {
            FloatingBarLayout(inputs = inputs, snackbars = snackbars, callbacks = callbacks, page = page)
        } else {
            NavigationSuiteScaffold(
                navigationItems = {
                    for (tab in inputs.tabs) {
                        TabItem(
                            tab = tab,
                            selected = tab == inputs.selected,
                            suiteType = inputs.suiteType,
                            onSelect = callbacks.onSelect,
                            onSummon = callbacks.onSummon.takeIf { inputs.canSummon },
                        )
                    }
                },
                modifier = Modifier.fillMaxSize(),
                navigationSuiteType = inputs.suiteType,
                state = scaffoldState,
                primaryActionContent = { if (inputs.docked) CollapseSidebarButton(onClick = callbacks.onCollapse) },
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    page()
                    ContinueOverlay(
                        button = inputs.continueButton,
                        barHidden = inputs.barHidden,
                        lift = 0.dp,
                        onClick = callbacks.onContinue,
                    )
                    SnackbarHost(
                        hostState = snackbars,
                        modifier =
                            Modifier
                                .align(Alignment.BottomCenter)
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                                .padding(bottom = 8.dp)
                                .tag(NavigationTags.NOTICES),
                    )
                }
            }
        }
        SummonHint(trigger = inputs.hintTrigger, playedTrigger = inputs.hintPlayed, onPlayed = callbacks.onHintPlayed)
    }
}

/**
 * The phone layout: the page runs to the bottom edge and the floating pill rides over it (the Flutter `RootShell` stack), so a tab
 * keeps its scrolling content clear of the bar through [LocalTabBarClearance]. The bar slides off the bottom when the scroll hides
 * it; the Continue button and the notices drop to the edge with it. A page's own snackbars ride above both through [LocalNoticeLift].
 */
@Composable
private fun FloatingBarLayout(
    inputs: SuiteInputs,
    snackbars: SnackbarHostState,
    callbacks: SuiteCallbacks,
    page: @Composable () -> Unit,
) {
    val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val mint = rememberNavBarStyle().value.mint()
    val clearance = (mint?.footprintDp()?.dp ?: TabBarMetrics.footprint) + inset
    val reduceMotion = rememberReduceMotion()
    // Lowered to the edge while the bar is away, as the Flutter shell does.
    val liftState = animateDpAsState(if (inputs.barHidden) inset else clearance, label = "lift")
    val lift by liftState
    val density = LocalDensity.current
    var continueHeightPx by remember { mutableIntStateOf(0) }
    val hasContinue = inputs.continueButton != null
    val noticeLift: () -> Dp =
        remember(liftState, inset, density, hasContinue) {
            {
                val continueDp = if (hasContinue) with(density) { continueHeightPx.toDp().value } else 0f
                TabBarMetrics.noticeLiftDp(liftState.value.value, inset.value, continueDp).dp
            }
        }
    Box(modifier = Modifier.fillMaxSize()) {
        // The Material scaffold this layout replaces supplied the ink that unstyled text reads, so it is given here.
        CompositionLocalProvider(
            LocalTabBarClearance provides clearance,
            LocalNoticeLift provides noticeLift,
            LocalContentColor provides MaterialTheme.colorScheme.onBackground,
        ) { page() }
        ContinueOverlay(
            button = inputs.continueButton,
            barHidden = false,
            lift = lift,
            onClick = callbacks.onContinue,
            onHeight = { height -> continueHeightPx = height },
        )
        SnackbarHost(
            hostState = snackbars,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = lift + 8.dp).tag(NavigationTags.NOTICES),
        )
        if (mint != null) {
            AnimatedVisibility(
                visible = !inputs.barHidden,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                MintShellBar(mint, inputs.tabs, inputs.selected, callbacks.onSelect, inset, pairs = inputs.pairs)
            }
        } else {
            AnimatedVisibility(
                visible = !inputs.barHidden,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = inset),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                BoundlessTabBar(
                    tabs = inputs.tabs,
                    selected = inputs.selected,
                    onSelect = callbacks.onSelect,
                    onSummon = callbacks.onSummon.takeIf { inputs.canSummon },
                    reduceMotion = reduceMotion,
                )
            }
        }
    }
}

// Over the floating bar's footprint at the end edge when [lift] is set; at the start of the Material bar's row when it is not.
@Composable
private fun BoxScope.ContinueOverlay(
    button: ContinueButton?,
    barHidden: Boolean,
    lift: Dp,
    onClick: () -> Unit,
    onHeight: (Int) -> Unit = {},
) {
    if (button == null) return
    val floating = lift > 0.dp
    val placement =
        if (floating) {
            Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = lift + TabBarMetrics.CONTINUE_GAP_DP.dp)
        } else {
            Modifier
                .align(Alignment.BottomStart)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .padding(start = 16.dp, bottom = 10.dp)
        }
    AnimatedVisibility(
        visible = floating || !barHidden,
        modifier = placement,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
    ) {
        ContinueReadingButton(button = button, onClick = onClick, modifier = Modifier.onSizeChanged { size -> onHeight(size.height) })
    }
}

// One tab of the bar or the docked sidebar. A press and hold summons the sidebar where the window can slide it over.
@Composable
private fun TabItem(
    tab: AppTab,
    selected: Boolean,
    suiteType: NavigationSuiteType,
    onSelect: (AppTab) -> Unit,
    onSummon: (() -> Unit)?,
) {
    NavigationSuiteItem(
        selected = selected,
        onClick = { onSelect(tab) },
        icon = { Icon(tab.icon(selected), contentDescription = null) },
        label = { Text(stringResource(tab.labelRes())) },
        modifier = Modifier.tag(tab.testTag).summonOnHold(onSummon),
        navigationSuiteType = suiteType,
    )
}
