package moe.boundless.desktop.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import moe.boundless.core.model.design.TextRole
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.LinkPage
import moe.boundless.core.model.navigation.NavBarStyle
import moe.boundless.core.model.navigation.ShellTabs
import moe.boundless.core.model.navigation.SidebarLayout
import moe.boundless.core.preferences.NavBarStylePreferences
import moe.boundless.data.account.AccountRepository
import moe.boundless.data.account.AccountState
import moe.boundless.desktop.app.DesktopBuild
import moe.boundless.desktop.platform.discord.DiscordPlatformBridge
import moe.boundless.desktop.ui.EmptyBlock
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.LocalShortcuts
import moe.boundless.desktop.ui.Shortcut
import moe.boundless.desktop.ui.account.openProfileLink
import moe.boundless.desktop.ui.browse.BrowseScreen
import moe.boundless.desktop.ui.community.CommunityTab
import moe.boundless.desktop.ui.community.FriendsLinks
import moe.boundless.desktop.ui.community.GuildLinks
import moe.boundless.desktop.ui.history.HistoryScreen
import moe.boundless.desktop.ui.interactive
import moe.boundless.desktop.ui.library.LibraryScreen
import moe.boundless.desktop.ui.more.MoreScreen
import moe.boundless.desktop.ui.nav.CommunityRoute
import moe.boundless.desktop.ui.nav.ContentFrame
import moe.boundless.desktop.ui.nav.HostScope
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.LocalPageHost
import moe.boundless.desktop.ui.nav.PageHostDriver
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.nav.RouteHost
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.search.SearchScreen
import moe.boundless.desktop.ui.tabs.StatsScreen
import moe.boundless.desktop.ui.tabs.TabLinks
import moe.boundless.desktop.ui.tabs.UpcomingScreen
import moe.boundless.desktop.ui.tabs.UpdatesScreen
import moe.boundless.feature.library.ContinueCard
import moe.boundless.feature.library.LibraryViewModel
import moe.boundless.feature.shell.QuickOpenRow
import moe.boundless.feature.shell.QuickOpenSections
import moe.boundless.feature.shell.ShellDestination
import moe.boundless.feature.shell.ShellEvent
import moe.boundless.feature.shell.ShellViewModel
import moe.boundless.kmp.navigation.TabGlyph
import moe.boundless.kmp.navigation.icon
import moe.boundless.kmp.ui.panel.BrandMark
import moe.boundless.kmp.ui.panel.GlassFills
import moe.boundless.kmp.ui.panel.GlassSurface
import moe.boundless.kmp.ui.panel.glassFill
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.panel
import moe.boundless.ui.app.shell.mint
import moe.boundless.ui.mint.MintNavStyle
import org.koin.core.parameter.parametersOf

/** The tabs this build draws. Each milestone of ADR 0019 adds the ones it builds; the others stay out of the sidebar until then. */
internal object DesktopTabs {
    val built: Set<AppTab> =
        setOf(
            AppTab.Library,
            AppTab.Browse,
            AppTab.Search,
            AppTab.History,
            AppTab.More,
            AppTab.Updates,
            AppTab.Upcoming,
            AppTab.Stats,
            AppTab.Community,
        )

    /**
     * The shell holder takes `isMac` to ask for the rules of a desktop window: the sidebar always docked, never a bar, and the
     * quick open sections. They are the rules of every window of this app, not only of a Mac.
     */
    const val DESKTOP_RULES: Boolean = true

    /** The tabs to list for the reader's [tabs], in their order, less the ones this build does not draw. */
    fun visible(tabs: List<AppTab>): List<AppTab> = tabs.filter { it in built }

    /** The tab whose page shows when [selected] is in front: itself, or the Library when its page is not built. */
    fun pageOf(selected: AppTab): AppTab = if (selected in built) selected else AppTab.Library

    /** The tab the sidebar marks: Community while a Community page is pushed and the tab is listed, else the tab in front. */
    fun markedOf(
        selected: AppTab,
        visible: List<AppTab>,
        inCommunity: Boolean,
    ): AppTab = if (inCommunity && AppTab.Community in visible) AppTab.Community else pageOf(selected)

    /** Whether a Friends link selects the Community tab (true) or pushes a Community page (false, the tab is not listed). */
    fun friendsInTab(visible: List<AppTab>): Boolean = AppTab.Community in visible

    /** Whether the separate Community item shows: the reader asked for it and the Community tab is not already listed. */
    fun showsCommunityItem(
        asked: Boolean,
        visible: List<AppTab>,
    ): Boolean = asked && AppTab.Community !in visible
}

/** The window's tabs: the docked sidebar and the page of the tab in front. */
@Composable
internal fun DesktopShell() {
    val shell = rememberHolder<ShellViewModel>(parameters = { parametersOf(DesktopTabs.DESKTOP_RULES) })
    val state by shell.state.collectAsState()
    val notices = LocalNotices.current
    val navigator = LocalNavigator.current
    val koin = LocalKoin.current
    val navStyle by remember(koin) {
        koin.getOrNull<NavBarStylePreferences>()?.style ?: flowOf(NavBarStyle.Default)
    }.collectAsState(NavBarStyle.Default)
    val visible = DesktopTabs.visible(state.tabs)
    val libraryGrid = rememberLazyGridState()

    // Discord shows the tab the reader is on whenever no reader is open: reported at startup and on every change, and never waited
    // for. A page pushed over the tabs is not a tab, so it keeps the card of the tab under it.
    val discord = remember(koin) { koin.getOrNull<DiscordPlatformBridge>() }
    val front = DesktopTabs.pageOf(state.selected)
    LaunchedEffect(discord, front) { discord?.screen(front) }

    GuildLinks.Collect { slug -> navigator.push(CommunityRoute.Guild(slug)) }
    // The link handler outlives a recomposition, so it reads the tabs as they are when the link arrives.
    val tabsNow by rememberUpdatedState(visible)
    FriendsLinks.Collect {
        if (DesktopTabs.friendsInTab(tabsNow)) {
            navigator.clear()
            shell.onEvent(ShellEvent.SelectTab(AppTab.Community))
        } else {
            navigator.push(CommunityRoute.Home)
        }
    }
    LaunchedEffect(state.navRequest?.id) {
        val request = state.navRequest ?: return@LaunchedEffect
        when (val destination = request.destination) {
            is ShellDestination.ShowTab -> {
                navigator.clear()
            }

            ShellDestination.CloseSidebar -> {}

            is ShellDestination.OpenSeries -> {
                navigator.push(Route.Series(destination.series.sourceId, destination.series.mangaId))
            }

            is ShellDestination.OpenChapter -> {
                navigator.push(
                    Route.Reader(destination.chapter.series.sourceId, destination.chapter.series.mangaId, destination.chapter.chapterId),
                )
            }

            is ShellDestination.OpenSources -> {
                navigator.push(Route.Sources(destination.prefillRepoUrl))
            }

            is ShellDestination.OpenProfile -> {
                openProfileLink(destination.username, koin, navigator, notices)
            }

            ShellDestination.OpenNavigationSettings -> {
                navigator.push(Route.NavigationSettings)
            }

            is ShellDestination.OpenPage -> {
                // The downloads notice and the boundless://downloads link land here, the tab pages through TabLinks.
                val target = TabLinks.routeOf(destination.page) ?: Route.Downloads.takeIf { destination.page == LinkPage.Downloads }
                target?.let { navigator.push(it) }
            }

            is ShellDestination.OpenThread -> {
                navigator.push(Route.ThreadComments(destination.threadId))
            }

            // The window closes with its own button.
            ShellDestination.ExitApp -> {}
        }
        shell.onEvent(ShellEvent.NavHandled(request.id))
    }
    val pages = LocalPageHost.current
    val choice = rememberSidebarChoice()
    var ready by remember { mutableStateOf(false) }
    var sheetOpen by remember { mutableStateOf(false) }
    val widthDp = remember { floatArrayOf(WIDTH_BEFORE_MEASURE) }
    val content = remember { ContentFrame() }
    val shortcuts = LocalShortcuts.current
    LaunchedEffect(shortcuts, visible) {
        shortcuts.events.collect { shortcut ->
            when (shortcut) {
                Shortcut.SettingsSearch -> {
                    if (navigator.top != Route.SettingsSearch) navigator.push(Route.SettingsSearch)
                }

                is Shortcut.TabDigit -> {
                    ShellTabs.tabForCommandDigit(visible, shortcut.digit)?.let {
                        navigator.clear()
                        shell.onEvent(ShellEvent.SelectTab(it))
                    }
                }

                Shortcut.ToggleSidebar -> {
                    choice.toggle(widthDp[0])
                }

                Shortcut.CheatSheet -> {
                    sheetOpen = !sheetOpen
                }

                Shortcut.Forward -> {
                    navigator.forward()
                }

                else -> {}
            }
        }
    }

    // The Library's Continue Reading shelf and the new chapters are read from the Library's own state holder, so the card and the badge
    // always say what the shelf says. The feed is wired a moment after the window opens, so the first frame and the first load of the
    // Library are not slowed by it, and the card then arrives with its own fade. Only the two small answers are watched, so a change of
    // the grid does not redraw the shell.
    var wired by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(FEED_DELAY_MS)
        wired = true
    }
    val feed = if (wired) rememberSidebarFeed(state.quickOpen, koin) else SidebarFeed.None
    val resume = feed.resume
    val newChapters = feed.newChapters
    val profile = feed.profile

    LaunchedEffect(Unit) { ready = true }
    CompositionLocalProvider(LocalSidebarChoice provides choice) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            LaunchedEffect(
                maxWidth,
                maxHeight,
            ) { shell.onEvent(ShellEvent.WindowResized(maxWidth.value.toDouble(), maxHeight.value.toDouble())) }
            widthDp[0] = maxWidth.value
            val rail = SidebarMetrics.rail(choice.rail, maxWidth.value)
            PageHostDriver()
            Row(
                Modifier
                    .fillMaxSize()
                    .onSizeChanged { content.window = it }
                    .graphicsLayer {
                        // The sidebar and the page beside it recede as the reader rushes in, and come back as it leaves.
                        val pose = pages.windowPose()
                        scaleX = pose.scale
                        scaleY = pose.scale
                        alpha = pose.alpha
                    },
            ) {
                Sidebar(
                    tabs = visible,
                    selected = DesktopTabs.markedOf(state.selected, visible, navigator.top is CommunityRoute),
                    compact = rail,
                    onToggle = { choice.toggle(widthDp[0]) },
                    openWidth = choice.width,
                    onResize = choice::resize,
                    onResizeDone = choice::keepWidth,
                    badges = mapOf(AppTab.Library to newChapters),
                    resume = resume,
                    onResume = {
                        navigator.clear()
                        shell.onEvent(ShellEvent.ContinueReading)
                    },
                    profile = profile,
                    onProfile = { navigator.push(if (profile is ProfileFooter.SignedIn) Route.Profile else Route.AccountSync) },
                    community = DesktopTabs.showsCommunityItem(choice.community, visible),
                    onCommunity = { navigator.push(CommunityRoute.Home) },
                    communitySelected = navigator.top is CommunityRoute && AppTab.Community !in visible,
                    // The Tab bar choice of Appearance; Glass, the phone's own bar, is the Ledger here.
                    style = navStyle.mint() ?: MintNavStyle.Ledger,
                ) {
                    // A sidebar item takes every pushed page off and shows its tab, whichever tab is in front.
                    navigator.clear()
                    shell.onEvent(ShellEvent.SelectTab(it))
                }
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .onPlaced { content.origin = it.positionInRoot().round() },
                ) {
                    val page = DesktopTabs.pageOf(state.selected)
                    // A tab arrives with a short fade and rise over the backdrop. The first one the window draws just appears.
                    key(page) {
                        val animate = remember { ready }
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    // The tab drifts and dims as a page slides over it, and comes back as it leaves.
                                    val pose = pages.tabsPose()
                                    translationX = pose.dx * size.width
                                    alpha = pose.alpha
                                }.tabEnter(animate),
                        ) { TabPage(page, visible, libraryGrid, shell) }
                    }
                    // The pages pushed over the tab stay beside the sidebar, so it can still be used.
                    RouteHost(scope = HostScope.Content, frame = content, drive = false)
                }
            }
            // The reader alone fills the window.
            RouteHost(scope = HostScope.Reader, drive = false)
            if (sheetOpen) ShortcutSheet { sheetOpen = false }
        }
    }
}

/** The card of the sidebar for [card] of the shelf, with the chapter the shell's own list names for the same title. */
internal fun resumeCardOf(
    card: ContinueCard,
    rows: List<QuickOpenRow>,
): ResumeCard =
    ResumeCard(
        key = card.key,
        title = card.title,
        chapter = rows.firstOrNull { it.series == card.series }?.chapterLabel,
        cover = card.cover,
        progress = card.progressPermille?.let { it / PERMILLE },
        newChapters = card.newChapters,
    )

/** What the foot of the sidebar shows for the [account]: nothing while it is read, the name and picture when signed in. */
internal fun profileFooterOf(account: AccountState): ProfileFooter =
    when (account) {
        AccountState.Loading -> {
            ProfileFooter.Hidden
        }

        AccountState.SignedOut -> {
            ProfileFooter.SignedOut
        }

        is AccountState.SignedIn -> {
            val profile = account.profile
            val name = profile?.displayName?.takeIf { it.isNotBlank() } ?: profile?.username ?: "Your account"
            ProfileFooter.SignedIn(name, profile?.username, profile?.avatarUrl?.takeIf { it.isNotBlank() })
        }
    }

private const val PERMILLE = 1000f

/** The page of [page], with the tab switch the library can ask for. */
@Composable
private fun TabPage(
    page: AppTab,
    visible: List<AppTab>,
    libraryGrid: LazyGridState,
    shell: ShellViewModel,
) {
    when (page) {
        AppTab.Library -> {
            LibraryScreen(
                grid = libraryGrid,
                onOpenBrowse = if (AppTab.Browse in visible) ({ shell.onEvent(ShellEvent.SelectTab(AppTab.Browse)) }) else null,
            )
        }

        AppTab.Browse -> {
            BrowseScreen()
        }

        AppTab.Search -> {
            SearchScreen()
        }

        AppTab.History -> {
            HistoryScreen()
        }

        AppTab.More -> {
            MoreScreen()
        }

        AppTab.Updates -> {
            UpdatesScreen()
        }

        AppTab.Upcoming -> {
            UpcomingScreen()
        }

        AppTab.Stats -> {
            StatsScreen()
        }

        AppTab.Community -> {
            CommunityTab()
        }
    }
}

private const val WIDTH_BEFORE_MEASURE = 1280f

private const val FEED_DELAY_MS = 900L

/** What the sidebar shows beyond its tabs: the card to continue, the count of new chapters and the account footer. */
internal data class SidebarFeed(
    val resume: ResumeCard?,
    val newChapters: Int,
    val profile: ProfileFooter,
) {
    companion object {
        val None = SidebarFeed(null, 0, ProfileFooter.Hidden)
    }
}

@Composable
private fun rememberSidebarFeed(
    rows: QuickOpenSections,
    koin: org.koin.core.Koin,
): SidebarFeed {
    val library = rememberHolder<LibraryViewModel>()
    val libraryState = library.state.collectAsState()
    val resume by remember(rows) {
        derivedStateOf {
            libraryState.value.continueReading
                .firstOrNull()
                ?.let { resumeCardOf(it, rows.continueReading) }
        }
    }
    val newChapters by remember(rows) {
        derivedStateOf { maxOf(libraryState.value.cards.sumOf { it.newChapters }, rows.updates.sumOf { it.newChapterCount }) }
    }
    val account by remember(koin) { koin.get<AccountRepository>().state }.collectAsState()
    return SidebarFeed(resume, newChapters, profileFooterOf(account))
}
