package moe.boundless.feature.shell

import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.SidebarPreference

/** One tab in the list the reader reorders. */
public data class TabRow(
    val tab: AppTab,
    /** The reader hid it. Never true for a tab that [locked]. */
    val hidden: Boolean,
    /** Library and More: always shown, so the switch is off for them. */
    val locked: Boolean,
    /** It is shown but the bar has no room for it, as in a layout made before the bar had a limit: the bar leaves it out. */
    val leftOut: Boolean = false,
)

/** One bar tab with the tab its double tap opens, and the tabs it could open. */
public data class PairRow(
    val tab: AppTab,
    /** The tab the second tap opens, or null for none. */
    val partner: AppTab?,
    /** The tabs the choice offers besides none: the shown tabs the bar leaves out, in the reader's order. */
    val choices: List<AppTab>,
)

/**
 * The tab the reader turned on while the bar was full. A bar holds a fixed number of tabs, so turning one on never adds a place:
 * the page asks which of the shown tabs it takes the place of, and [candidates] are those, in the bar's order.
 */
public data class TabReplacement(
    val tab: AppTab,
    val candidates: List<AppTab>,
)

/**
 * The page that edits the layout (the Flutter Settings, Appearance, Navigation page). Which rows a platform offers is the
 * view's: hide on scroll and the Continue button are not for the Mac, Confirm Before Exiting is Android's, the sidebar choice
 * is for tablets.
 */
public data class NavigationSettingsUiState(
    val isLoaded: Boolean = false,
    /** Every tab, in the reader's order, hidden ones included. */
    val rows: List<TabRow> = emptyList(),
    /** How many tabs the bar holds, Library and More among them, or null beside a docked sidebar, which has room for all. */
    val capacity: Int? = null,
    /** With pairs: how many tabs the bar holds. The shown tabs past it are the rows marked left out, and each is the double tap partner of a bar tab. */
    val barSize: Int? = null,
    /** With pairs: every bar tab with its double tap partner, in the bar's order. Empty where the bar holds every shown tab. */
    val pairRows: List<PairRow> = emptyList(),
    /** How many tabs are shown. */
    val shownCount: Int = 0,
    /** The tab turned on while the bar was full, waiting for the choice of the tab it replaces. Null when nothing waits. */
    val replacement: TabReplacement? = null,
    /** The layout differs from the stock five tabs, which is when Restore Default Tabs is offered. */
    val isCustom: Boolean = false,
    val hideBarOnScroll: Boolean = false,
    val continueButton: Boolean = false,
    val confirmExit: Boolean = false,
    val sidebarPreference: SidebarPreference = SidebarPreference.Auto,
)

/** What the reader can do on the Navigation page. */
public sealed interface NavigationSettingsEvent {
    /** A reorderable list's move: the tab at [oldIndex] ends at [newIndex] once it is out of its old place. */
    public data class MoveTab(
        val oldIndex: Int,
        val newIndex: Int,
    ) : NavigationSettingsEvent

    /** Moves [tab] one place up. For a screen reader and a keyboard, which cannot drag. */
    public data class MoveTabUp(
        val tab: AppTab,
    ) : NavigationSettingsEvent

    /** Moves [tab] one place down. */
    public data class MoveTabDown(
        val tab: AppTab,
    ) : NavigationSettingsEvent

    /**
     * Shows or hides [tab]. Library and More ignore it. Showing a tab while the bar is full changes nothing yet: the state gets a
     * [NavigationSettingsUiState.replacement] and the page asks which tab it takes the place of.
     */
    public data class SetTabHidden(
        val tab: AppTab,
        val hidden: Boolean,
    ) : NavigationSettingsEvent

    /** Shows [tab] in the place of [replaced], which is hidden: the answer to a [NavigationSettingsUiState.replacement]. */
    public data class ReplaceTab(
        val tab: AppTab,
        val replaced: AppTab,
    ) : NavigationSettingsEvent

    /** The reader backed out of choosing which tab to replace. */
    public data object CancelReplacement : NavigationSettingsEvent

    /** Sets the tab [partner] opens on a double tap of [tab], or none for null. A partner another tab held changes places with it. */
    public data class SetPair(
        val tab: AppTab,
        val partner: AppTab?,
    ) : NavigationSettingsEvent

    /** Back to the stock order with every tab shown. The switches stay. */
    public data object RestoreDefaultTabs : NavigationSettingsEvent

    /** Turns Hide Tab Bar While Scrolling on or off. */
    public data class SetHideBarOnScroll(
        val enabled: Boolean,
    ) : NavigationSettingsEvent

    /** Turns the Continue Reading button on or off. */
    public data class SetContinueButton(
        val enabled: Boolean,
    ) : NavigationSettingsEvent

    /** Turns Confirm Before Exiting on or off. */
    public data class SetConfirmExit(
        val enabled: Boolean,
    ) : NavigationSettingsEvent

    /** Chooses whether a tablet window docks the sidebar. */
    public data class SetSidebarPreference(
        val preference: SidebarPreference,
    ) : NavigationSettingsEvent
}
