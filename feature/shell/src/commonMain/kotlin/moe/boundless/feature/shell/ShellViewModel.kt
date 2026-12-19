package moe.boundless.feature.shell

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.CommunityHandoff
import moe.boundless.core.common.CommunityHandoffSegment
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.NavRequest
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.SearchHandoff
import moe.boundless.core.model.library.LibraryUpdateRequest
import moe.boundless.core.model.library.UpdateTrigger
import moe.boundless.core.model.navigation.AppLinkParser
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.LinkRoute
import moe.boundless.core.model.navigation.LinkRouter
import moe.boundless.core.model.navigation.NavLayout
import moe.boundless.core.model.navigation.RootBackAction
import moe.boundless.core.model.navigation.RootBackPolicy
import moe.boundless.core.model.navigation.RootBackState
import moe.boundless.core.model.navigation.ShellChrome
import moe.boundless.core.model.navigation.ShellTabs
import moe.boundless.core.model.navigation.SidebarPreference
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.preferences.NavLayoutPreferences
import moe.boundless.core.preferences.SidebarPreferences
import moe.boundless.core.tracing.TraceNames
import moe.boundless.core.tracing.TraceSpan
import moe.boundless.core.tracing.Tracer
import moe.boundless.data.library.LibraryUpdateRunner
import moe.boundless.data.tracking.TrackerCallback
import moe.boundless.data.tracking.TrackerCallbackInbox
import moe.boundless.feature.shell.resume.ResumeStores
import moe.boundless.feature.shell.resume.ShellResume
import kotlin.time.Clock

/**
 * State holder of the tab shell (design section 12). It decides what the shell draws and where a request goes, and both
 * platforms draw exactly that: the tabs the reader keeps and their order, the one in front, whether a bar, a docked sidebar or
 * a drawer shows in this window ([ShellUiState.chrome]), what back does, and what a link or a shortcut asks for.
 *
 * It also continues reading (design sections 9 and 12.4): the floating button over the Library, `boundless://continue` and, on a
 * Mac, the two sections of the sidebar all resume a title, which ends on the chapter or, when the chapter cannot be pinned down,
 * on the title's page, where the chapter question is asked. The button's History read runs only while the button can show, and
 * the sidebar's only on a Mac. The signed in reader's profile name is the account slice's: until it ships the router gets no name
 * and `boundless://profile` shows the More tab.
 *
 * A double tap on the Library or Updates tab starts the update check that pull to refresh starts, through [libraryUpdates]. The
 * check joins one that is already running, and the two pages already show the progress of a running check.
 */
public class ShellViewModel internal constructor(
    private val isMac: Boolean,
    layoutPreferences: NavLayoutPreferences,
    private val sidebarPreferences: SidebarPreferences,
    private val tabRequests: TabSwitchRequests,
    private val linkRequests: AppLinkRequests,
    private val errorLog: ErrorLog,
    private val clock: Clock,
    stores: ResumeStores,
    tracer: Tracer,
    private val searchHandoff: SearchHandoff = SearchHandoff(),
    private val trackerCallbacks: TrackerCallbackInbox? = null,
    private val handoffRequests: HandoffRequests = HandoffRequests(),
    private val libraryUpdates: LibraryUpdateRunner? = null,
    /** The signed in reader's username now, or null signed out or before the profile has loaded. */
    private val ownUsername: () -> String? = { null },
    /** A phone bar keeps its five tabs and the rest become the partners of double tap pairs, so no shown tab is left out. */
    private val layers: Boolean = false,
    /** Where a link leaves the Community segment to open. */
    private val communityHandoff: CommunityHandoff = CommunityHandoff(),
) : ScreenViewModel<ShellUiState, ShellEvent>() {
    private val doubleTap = TabDoubleTap()
    private var windowWidth: Double? = null
    private var windowHeight: Double = 0.0
    private var reduceMotion = false

    private val mutableState = MutableStateFlow(ShellUiState(chrome = chromeFor(NavLayout(), SidebarPreference.Auto, AppTab.Library)))
    override val state: StateFlow<ShellUiState> = mutableState.asStateFlow()

    private val ids = IdSequence()
    private val back = RootBackPolicy()

    // Used on the main thread only. Ends with the first loaded state, or with the holder.
    private var firstLoad: TraceSpan? = tracer.begin(TraceNames.SCREEN_SHELL)

    private val resume =
        ShellResume.of(
            scope = viewModelScope,
            stores = stores,
            onButton = { button -> mutableState.update { it.copy(continueButton = button) } },
            onQuickOpen = { sections -> mutableState.update { it.copy(quickOpen = sections) } },
            onOpen = ::push,
            now = { clock.now().toEpochMilliseconds() },
        )

    init {
        // The button's History read runs only while the chrome says the button can show; the sidebar sections only on a Mac.
        resume.watchButton(mutableState.map { it.chrome.showsContinueButton })
        if (isMac) resume.watchQuickOpen()
        viewModelScope.launch {
            combine(
                layoutPreferences.layout,
                sidebarPreferences.preference,
                sidebarPreferences.summonLearned,
            ) { layout, preference, learned ->
                Stored(layout, preference, learned)
            }.collect { stored ->
                mutableState.update {
                    reconcile(
                        it.copy(
                            isLoaded = true,
                            layout = stored.layout,
                            sidebarPreference = stored.preference,
                            sidebarSummonLearned = stored.learned,
                        ),
                    )
                }
                endFirstLoad()
            }
        }
        // A request made before the layout was read waits for it: it must be judged against the tabs the reader keeps.
        viewModelScope.launch {
            mutableState.first { it.isLoaded }
            tabRequests.pending.collect { if (it != null) takeTabRequest() }
        }
        viewModelScope.launch {
            mutableState.first { it.isLoaded }
            linkRequests.pending.collect { queued -> if (queued.isNotEmpty()) linkRequests.drain().forEach(::openLink) }
        }
        // A chapter handed over from the owner's other device opens like Continue Reading does, under the same gates.
        viewModelScope.launch {
            mutableState.first { it.isLoaded }
            handoffRequests.pending.collect { queued -> if (queued.isNotEmpty()) handoffRequests.drain().forEach(resume::openHandoff) }
        }
    }

    override fun onCleared() {
        endFirstLoad()
        super.onCleared()
    }

    override fun onEvent(event: ShellEvent) {
        when (event) {
            is ShellEvent.SelectTab -> {
                select(event.tab)
            }

            is ShellEvent.TabTapped -> {
                tabTapped(event.tab)
            }

            is ShellEvent.WindowResized -> {
                windowWidth = event.width
                windowHeight = event.height
                mutableState.update(::reconcile)
            }

            is ShellEvent.ReduceMotionChanged -> {
                reduceMotion = event.enabled
                mutableState.update(::reconcile)
            }

            is ShellEvent.BackPressed -> {
                backPressed(event.sidebarOpen)
            }

            ShellEvent.PinSidebar -> {
                viewModelScope.launch { sidebarPreferences.setPreference(SidebarPreference.Shown) }
            }

            ShellEvent.CollapseSidebar -> {
                collapseSidebar()
            }

            ShellEvent.SidebarSummoned -> {
                viewModelScope.launch { sidebarPreferences.markSummonLearned() }
            }

            is ShellEvent.OpenLink -> {
                openLink(event.text)
            }

            ShellEvent.ContinueReading -> {
                resume.resumeButton()
            }

            is ShellEvent.OpenQuickRow -> {
                resume.openQuickRow(event.key)
            }

            is ShellEvent.NoticeShown -> {
                mutableState.update { if (it.notice?.id == event.id) it.copy(notice = null) else it }
            }

            is ShellEvent.CommunityHandled -> {
                mutableState.update { if (it.communityRequest?.id == event.id) it.copy(communityRequest = null) else it }
            }

            is ShellEvent.NavHandled -> {
                mutableState.update { if (it.navRequest?.id == event.id) it.copy(navRequest = null) else it }
            }
        }
    }

    private fun select(tab: AppTab): AppTab? {
        val shown = mutableState.value
        val accepted = ShellTabs.accept(tab, shown.tabs + shown.layers) ?: return null
        mutableState.update { reconcile(it.copy(selected = accepted)) }
        return accepted
    }

    // A tap selects the tab at once, so the tab never waits on the second tap, and a second tap on Library or Updates checks the library.
    private fun tabTapped(tab: AppTab) {
        val accepted = select(tab) ?: return
        if (doubleTap.tapped(accepted, clock.now().toEpochMilliseconds()) && accepted in LIBRARY_CHECK_TABS) checkLibrary()
    }

    // The check pull to refresh runs: it joins one that is running, and the Library header and the Updates tab show its progress. It
    // is not tied to the tab in front, so leaving the page does not stop it, as with Update All.
    private fun checkLibrary() {
        val runner = libraryUpdates ?: return
        viewModelScope.launch { withContext(NonCancellable) { runner.run(MANUAL_CHECK) } }
    }

    // A request for a tab the reader hid shows Library, as a link does (the owner's rule; the Flutter app drops such a request).
    private fun takeTabRequest() {
        val tab = tabRequests.consume() ?: return
        showTab(ShellTabs.landing(tab, mutableState.value.layout))
    }

    private fun showTab(tab: AppTab) {
        val request = request(ShellDestination.ShowTab(tab))
        mutableState.update { reconcile(it.copy(selected = tab, navRequest = request)) }
    }

    private fun backPressed(sidebarOpen: Boolean) {
        val confirm = mutableState.value.layout.confirmExit
        when (back.onBack(RootBackState(sidebarOpen = sidebarOpen, confirmExit = confirm), clock.now().toEpochMilliseconds())) {
            RootBackAction.CloseSidebar -> push(ShellDestination.CloseSidebar)
            RootBackAction.AskToConfirm -> raiseNotice(ShellNoticeKind.PressBackAgainToExit)
            RootBackAction.Exit -> push(ShellDestination.ExitApp)
            RootBackAction.YieldToScreen -> Unit
        }
    }

    private fun collapseSidebar() {
        viewModelScope.launch { sidebarPreferences.setPreference(SidebarPreference.Hidden) }
        raiseNotice(ShellNoticeKind.SidebarHidden)
    }

    private fun raiseNotice(kind: ShellNoticeKind) {
        val notice = ShellNotice(ids.next(), kind)
        mutableState.update { it.copy(notice = notice) }
    }

    /** Parses [text] and does what the router decides. A link never throws and never installs anything. */
    private fun openLink(text: String) {
        val current = mutableState.value
        when (val route = LinkRouter.route(AppLinkParser.parse(text), current.layout, ownUsername = ownUsername())) {
            is LinkRoute.SwitchTab -> {
                showTab(route.tab)
            }

            is LinkRoute.SearchFor -> {
                if (route.tab == AppTab.Search) searchHandoff.request(route.query)
                showTab(route.tab)
            }

            is LinkRoute.OpenSeries -> {
                push(ShellDestination.OpenSeries(route.series))
            }

            is LinkRoute.AddRepository -> {
                push(ShellDestination.OpenSources(route.url))
            }

            is LinkRoute.OpenPage -> {
                push(ShellDestination.OpenPage(route.page))
            }

            is LinkRoute.OpenProfile -> {
                push(ShellDestination.OpenProfile(route.username, route.own))
            }

            is LinkRoute.OpenThread -> {
                push(ShellDestination.OpenThread(route.threadId))
            }

            // The Community home takes the Friends segment from the handoff. A hidden tab is not skipped for Library: More opens the page.
            LinkRoute.OpenFriends -> {
                communityHandoff.request(CommunityHandoffSegment.Friends)
                if (current.layout.isHidden(AppTab.Community)) {
                    val request = request(ShellDestination.ShowTab(AppTab.More))
                    val community = NavRequest(ids.next(), Unit)
                    mutableState.update { reconcile(it.copy(selected = AppTab.More, navRequest = request, communityRequest = community)) }
                } else {
                    showTab(AppTab.Community)
                }
            }

            // With nothing to resume the Flutter app shows the Library.
            LinkRoute.ResumeReading -> {
                resume.continueFromLink { showTab(AppTab.Library) }
            }

            is LinkRoute.CompleteTrackerSignIn -> {
                val tracker = TrackerId.of(route.callback.tracker)
                if (tracker == null || trackerCallbacks == null) {
                    errorLog.record(
                        "A ${route.callback.tracker} sign in link arrived and could not be completed; ignored.",
                        LogLevel.Warning,
                    )
                } else {
                    val link = route.callback
                    trackerCallbacks.offer(TrackerCallback(tracker, link.code, link.error, link.state, link.issuer))
                }
            }

            is LinkRoute.Ignore -> {
                errorLog.record(route.logMessage, LogLevel.Warning)
            }
        }
    }

    private fun endFirstLoad() {
        firstLoad?.end()
        firstLoad = null
    }

    private fun push(destination: ShellDestination) {
        val request = request(destination)
        mutableState.update { it.copy(navRequest = request) }
    }

    private fun request(destination: ShellDestination): NavRequest<ShellDestination> = NavRequest(ids.next(), destination)

    /**
     * The tabs, the tab in front and the chrome that follow from the layout, the preference and the window. A bar holds five tabs:
     * iOS folds a sixth into a system More list beside ours, which breaks the bar, so a bar gets the five the layout names first
     * (Library and More always among them) and, where [layers] is on, the others as the partners of double tap pairs. A docked sidebar gets them all.
     */
    private fun reconcile(state: ShellUiState): ShellUiState {
        val bar = chromeFor(state.layout, state.sidebarPreference, AppTab.Library).showsTabBar
        val tabs = if (bar) state.layout.barTabs() else state.layout.visibleTabs
        val extra = if (bar && layers) state.layout.leftOut() else emptyList()
        val selected = ShellTabs.resolve(state.selected, tabs + extra)
        return state.copy(
            tabs = tabs,
            layers = extra,
            pairs = if (extra.isEmpty()) emptyMap() else state.layout.pairsFor(),
            selected = selected,
            chrome = chromeFor(state.layout, state.sidebarPreference, selected),
        )
    }

    private fun chromeFor(
        layout: NavLayout,
        preference: SidebarPreference,
        selected: AppTab,
    ): ShellChrome {
        val width = windowWidth
        // Before the first measure a phone shows its bar. A Mac window is the docked sidebar whatever its size.
        if (width == null && !isMac) return ShellChrome.Compact
        return ShellChrome.of(layout, preference, isMac, width ?: 0.0, windowHeight, selected, reduceMotion)
    }

    private class Stored(
        val layout: NavLayout,
        val preference: SidebarPreference,
        val learned: Boolean,
    )

    private companion object {
        /** The two tabs that show what a library check finds. */
        val LIBRARY_CHECK_TABS = setOf(AppTab.Library, AppTab.Updates)

        val MANUAL_CHECK = LibraryUpdateRequest(trigger = UpdateTrigger.Manual)
    }
}
