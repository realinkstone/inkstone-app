package moe.boundless.core.model.navigation

/**
 * The rules that pick a tab, shared by both shells, the links and the home screen shortcuts, so none of them indexes the
 * default order by position (the Flutter `shell_tabs.dart`).
 */
public object ShellTabs {
    /** The tabs a home screen shortcut can open: More is the one a shortcut saves the least trip to. */
    private val SHORTCUT_TABS: Set<AppTab> = setOf(AppTab.Library, AppTab.Browse, AppTab.Search, AppTab.History)

    /** The place of [tab] among [tabs], or null when it is not shown. */
    public fun indexOf(
        tabs: List<AppTab>,
        tab: AppTab,
    ): Int? = tabs.indexOf(tab).takeIf { it >= 0 }

    /**
     * The tab to show when [selected] is wanted: itself while it is shown, else Library, which is always shown. A tab that was
     * hidden under the reader's feet falls back to Library, not to a neighbor.
     */
    public fun resolve(
        selected: AppTab,
        visible: List<AppTab>,
    ): AppTab =
        when {
            selected in visible -> selected
            AppTab.Library in visible -> AppTab.Library
            else -> visible.firstOrNull() ?: AppTab.Library
        }

    /**
     * What choosing [requested] in the bar or the sidebar does: the tab itself while it is shown, else nothing (null). A link or a
     * shortcut is different: it always lands somewhere, on Library for a hidden tab, see [landing].
     */
    public fun accept(
        requested: AppTab,
        visible: List<AppTab>,
    ): AppTab? = requested.takeIf { it in visible }

    /** Where a link to [requested] lands: the tab itself, or Library when the reader hid it. Library and More are never hidden. */
    public fun landing(
        requested: AppTab,
        layout: NavLayout,
    ): AppTab = if (layout.isHidden(requested)) AppTab.Library else requested

    /** The tabs the home screen shortcuts offer: Library, Browse, Search and History in the reader's order, hidden ones left out. */
    public fun shortcutTabs(layout: NavLayout): List<AppTab> = layout.visibleTabs.filter { it in SHORTCUT_TABS }

    /**
     * The digit that opens the tab at [index] with Command on a Mac: 1 for the first shown tab. Null past the ninth, and for a
     * negative index.
     */
    public fun commandDigit(index: Int): Int? = (index + 1).takeIf { index >= 0 && it <= MAX_COMMAND_DIGIT }

    /** The tab Command and [digit] opens among [tabs], or null for a digit with no tab. */
    public fun tabForCommandDigit(
        tabs: List<AppTab>,
        digit: Int,
    ): AppTab? = tabs.getOrNull(digit - 1)?.takeIf { digit in 1..MAX_COMMAND_DIGIT }

    private const val MAX_COMMAND_DIGIT: Int = 9
}
