package moe.boundless.feature.shell

import moe.boundless.core.common.NavRequest
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.LinkPage
import moe.boundless.core.model.navigation.NavLayout
import moe.boundless.core.model.navigation.ShellChrome
import moe.boundless.core.model.navigation.SidebarPreference

/** The floating Continue Reading button over the Library: the title read last and the chapter it stopped at. */
public data class ContinueButton(
    val series: SeriesRef,
    val title: String,
    /** The chapter label as the source wrote it, for the accessibility label "Continue reading TITLE, CHAPTER". */
    val chapterLabel: String,
)

/** One row of a quick open section of the Mac sidebar: a cover, a title and one line under it. */
public data class QuickOpenRow(
    /** The stable key of the lazy list. */
    val key: String,
    val series: SeriesRef,
    val title: String,
    val cover: ImageRef?,
    /** The chapter the reader stopped at, for a Continue Reading row. Null for an Updates row. */
    val chapterLabel: String? = null,
    /** How many new chapters the title has, for an Updates row. Zero for a Continue Reading row. */
    val newChapterCount: Int = 0,
    /** How far into [chapterLabel] the reader is, 0 to 1, for a Continue Reading row. Null for an Updates row. */
    val progress: Double? = null,
)

/**
 * The two sections the Mac sidebar lists under the tabs (the Flutter `QuickOpenSections`): the five titles read most recently,
 * one row each, and the five library titles with the most new chapters. A section with no rows is not drawn.
 */
public data class QuickOpenSections(
    val continueReading: List<QuickOpenRow> = emptyList(),
    val updates: List<QuickOpenRow> = emptyList(),
)

/** What the shell asks the reader to see once: a sentence of the platform's own words, chosen by [kind]. */
public data class ShellNotice(
    val id: Long,
    val kind: ShellNoticeKind,
)

/** The notices the shell raises. The view words each in its own language. */
public enum class ShellNoticeKind {
    /** Confirm Before Exiting is on and back was pressed once: "Press back again to exit". */
    PressBackAgainToExit,

    /**
     * The reader collapsed the docked sidebar. The view says how to bring it back in the platform's own words (on Android "Swipe in
     * from the left edge or hold the tab bar", on an iPad the sidebar button), with an action to the Navigation page.
     */
    SidebarHidden,
}

/**
 * Where the shell asks the navigation layer to go. A screen pushed over the tabs covers the tab bar and the sidebar, as every
 * pushed route does in the Flutter app (one shared navigator), so a destination that lands on a tab says to remove the pushed
 * screens first.
 */
public sealed interface ShellDestination {
    /** Show [tab]: remove every pushed screen, then select it. */
    public data class ShowTab(
        val tab: AppTab,
    ) : ShellDestination

    /** Push the page of [series]. */
    public data class OpenSeries(
        val series: SeriesRef,
    ) : ShellDestination

    /** Push the reader at [chapter]. The reader slice routes it; until it ships the shells accept the request and drop it. */
    public data class OpenChapter(
        val chapter: ChapterRef,
    ) : ShellDestination

    /** Push the Sources page, with [prefillRepoUrl] in the add field when a link carried an address. */
    public data class OpenSources(
        val prefillRepoUrl: String? = null,
    ) : ShellDestination

    /** Push a Settings page that a link names. A page whose slice is not built is accepted and dropped. */
    public data class OpenPage(
        val page: LinkPage,
    ) : ShellDestination

    /** Push the Navigation settings page, from the sidebar's collapse notice. */
    public data object OpenNavigationSettings : ShellDestination

    /**
     * Open the profile of [username]: the Profile page when it is the signed in reader's own ([own]), else its public page on the
     * website ([moe.boundless.core.model.navigation.WebPages.profile]), in a browser so a link the app handles cannot come back.
     */
    public data class OpenProfile(
        val username: String,
        val own: Boolean = false,
    ) : ShellDestination

    /** Push the comments of the thread [threadId] a shared link names. */
    public data class OpenThread(
        val threadId: String,
    ) : ShellDestination

    /** Close the sidebar that slid over the page. */
    public data object CloseSidebar : ShellDestination

    /** Leave the app (Android). */
    public data object ExitApp : ShellDestination
}

/**
 * Everything the shell draws around the pages: the tabs and their order, the one in front, and what the window allows. Both
 * platforms read [chrome] and [tabs] and never decide for themselves whether a bar, a docked sidebar or a drawer shows.
 */
public data class ShellUiState(
    /** The stored layout has been read; until then the shell shows the stock tabs. */
    val isLoaded: Boolean = false,
    val layout: NavLayout = NavLayout(),
    /** The tabs shown, in the reader's order. Library and More are always among them. */
    val tabs: List<AppTab> = AppTab.Stock,
    /** Shown tabs a phone bar has no room for, in the reader's order: each is the partner of a bar tab in [pairs]. Empty beside a sidebar. */
    val layers: List<AppTab> = emptyList(),
    /**
     * The double tap pairs of a phone bar: bar tab to the left out tab its second tap opens. Every tab of [layers] is a value, so none
     * is out of reach. While a partner is in front its slot is the selected one. Empty beside a sidebar and where [layers] is off.
     */
    val pairs: Map<AppTab, AppTab> = emptyMap(),
    /** The tab in front. Library until the reader chooses another, and again when the one in front is hidden. */
    val selected: AppTab = AppTab.Library,
    val sidebarPreference: SidebarPreference = SidebarPreference.Auto,
    /** The reader has summoned the sidebar on this device, so the launch hint stops. */
    val sidebarSummonLearned: Boolean = false,
    /** What the window and the layout allow: bar, docked sidebar, drawer, hide on scroll, the Continue button. */
    val chrome: ShellChrome = ShellChrome.Compact,
    /** The Continue Reading button, when [ShellChrome.showsContinueButton] and there is a title to continue. */
    val continueButton: ContinueButton? = null,
    /** The Mac sidebar sections. Empty on every other platform. */
    val quickOpen: QuickOpenSections = QuickOpenSections(),
    val notice: ShellNotice? = null,
    val navRequest: NavRequest<ShellDestination>? = null,
    /**
     * Set with a `ShowTab(More)` request when a link needs the Community page while its tab is hidden (`boundless://friends`): after
     * showing More, push the Community home, which opens on the segment waiting in `CommunityHandoff`. Answer with
     * [ShellEvent.CommunityHandled]. A shown Community tab is just `ShowTab(Community)`.
     */
    val communityRequest: NavRequest<Unit>? = null,
)

/** What the shell is told. */
public sealed interface ShellEvent {
    /** The reader chose [tab] in the bar, the sidebar or the drawer. The tab already in front stays in front. */
    public data class SelectTab(
        val tab: AppTab,
    ) : ShellEvent

    /**
     * The reader tapped [tab] in the bar or a docked sidebar, including the tab already in front. It selects the tab as [SelectTab]
     * does and counts the tap: a second tap on Library or Updates within a moment starts the update check that pull to refresh starts.
     */
    public data class TabTapped(
        val tab: AppTab,
    ) : ShellEvent

    /** The window is now this big, in dp or points. Sent on the first layout and on every resize or fold. */
    public data class WindowResized(
        val width: Double,
        val height: Double,
    ) : ShellEvent

    /** The reader asked for reduced motion (or stopped asking), which keeps the tab bar from sliding away. */
    public data class ReduceMotionChanged(
        val enabled: Boolean,
    ) : ShellEvent

    /**
     * Back was pressed while the tabs are in front and the handler is on: [sidebarOpen] says whether the sidebar is slid over
     * the page. A screen that holds back (the Library with titles selected) takes the press before this is sent, but only while the
     * sidebar is closed: its handler is off while the sidebar is open, so the first press closes the sidebar, as in Flutter.
     */
    public data class BackPressed(
        val sidebarOpen: Boolean,
    ) : ShellEvent

    /** The reader pinned the summoned sidebar, which docks it for good. */
    public data object PinSidebar : ShellEvent

    /** The reader collapsed the docked sidebar, which leaves the bar and a sidebar to summon. */
    public data object CollapseSidebar : ShellEvent

    /** The reader summoned the sidebar by an edge drag, a press and hold or a shortcut. */
    public data object SidebarSummoned : ShellEvent

    /** A link arrived as text: from an intent, a URL, a notification or a push message. */
    public data class OpenLink(
        val text: String,
    ) : ShellEvent

    /** The reader tapped the Continue Reading button. */
    public data object ContinueReading : ShellEvent

    /** The reader tapped a row of the Mac sidebar: a Continue Reading row resumes the title, an Updates row opens its page. */
    public data class OpenQuickRow(
        val key: String,
    ) : ShellEvent

    /** The view showed the notice with this id once. */
    public data class NoticeShown(
        val id: Long,
    ) : ShellEvent

    /** The view performed the request with this id. */
    public data class NavHandled(
        val id: Long,
    ) : ShellEvent

    /** The view pushed the Community home for [ShellUiState.communityRequest] with this id. */
    public data class CommunityHandled(
        val id: Long,
    ) : ShellEvent
}
