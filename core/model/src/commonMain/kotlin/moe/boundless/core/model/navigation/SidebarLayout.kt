package moe.boundless.core.model.navigation

import kotlin.math.min

/**
 * Whether a tablet window docks the sidebar (the Flutter `SidebarPreference`). [Auto] docks it from [SidebarLayout.DOCK_WIDTH]
 * wide, [Shown] from [SidebarLayout.MIN_WIDTH], and [Hidden] never: it is then summoned over the page.
 */
public enum class SidebarPreference(
    /** The name the preference is stored under. The Flutter names, so a restored setting is a plain copy. */
    public val storedName: String,
) {
    Auto("auto"),
    Shown("shown"),
    Hidden("hidden"),
    ;

    /** The way back from a stored name. */
    public companion object {
        /** The preference stored under [name], or [Auto] for a name this build does not know. */
        public fun ofStoredName(name: String?): SidebarPreference = entries.firstOrNull { it.storedName == name } ?: Auto
    }
}

/** How the sidebar is shown in one window. */
public enum class SidebarMode {
    /** Phones and narrow windows: neither a docked sidebar nor a drawer. Only the tab bar. */
    None,

    /** A tablet window with the sidebar not docked: the tab bar, and the sidebar slides over from the leading edge. */
    Drawer,

    /** The sidebar stands beside the page and the tab bar is gone. Every Mac window is this. */
    Docked,
}

/**
 * The one rule that decides, from the window and the reader's preference, whether the sidebar stands beside the page, slides
 * over it or does not exist (the Flutter `adaptive_layout.dart` and `RootShell._syncSidebar`). Both platforms call it with the
 * size of the window in dp or points, so a foldable, an iPad in Split View and a resized window agree. All sizes are in dp or
 * points.
 */
public object SidebarLayout {
    /** From this width `Auto` docks the sidebar. */
    public const val DOCK_WIDTH: Double = 1000.0

    /** The narrowest window that may show the sidebar at all. It leaves the page 480 wide, wider than any upright phone. */
    public const val MIN_WIDTH: Double = 700.0

    /** The shortest side a tablet class window has. A phone stays phone class in landscape. */
    public const val TABLET_SHORTEST_SIDE: Double = 600.0

    /** The width of the sidebar. */
    public const val WIDTH: Double = 220.0

    /** The width of the strip at the leading edge whose inward drag summons the sidebar. */
    public const val EDGE_WIDTH: Double = 24.0

    /** Whether a window of this size has room for the sidebar, docked or summoned. */
    public fun fits(
        windowWidth: Double,
        windowHeight: Double,
    ): Boolean = min(windowWidth, windowHeight) >= TABLET_SHORTEST_SIDE && windowWidth >= MIN_WIDTH

    /**
     * How the sidebar is shown. A Mac has its own shell and always docks it (View, Hide Sidebar is the system's). Anything else
     * needs [fits]; then [SidebarPreference.Auto] docks it from [DOCK_WIDTH], [SidebarPreference.Shown] always, and
     * [SidebarPreference.Hidden] never.
     */
    public fun mode(
        preference: SidebarPreference,
        isMac: Boolean,
        windowWidth: Double,
        windowHeight: Double,
    ): SidebarMode {
        if (isMac) return SidebarMode.Docked
        if (!fits(windowWidth, windowHeight)) return SidebarMode.None
        val docked =
            when (preference) {
                SidebarPreference.Auto -> windowWidth >= DOCK_WIDTH
                SidebarPreference.Shown -> true
                SidebarPreference.Hidden -> false
            }
        return if (docked) SidebarMode.Docked else SidebarMode.Drawer
    }
}

/**
 * What the shell draws around the page in one window, so Android and Apple decide the same thing from the same facts.
 */
public data class ShellChrome(
    val sidebar: SidebarMode,
    /** The tab bar is drawn. It is gone beside a docked sidebar. */
    val showsTabBar: Boolean,
    /** The sidebar can be summoned over the page: an edge drag, a press and hold on the bar, a shortcut. */
    val canSummonSidebar: Boolean,
    /** The bar slides away while the reader scrolls down. Only a bar can, and a reader who asked for reduced motion keeps it put. */
    val barHidesOnScroll: Boolean,
    /** The floating Continue Reading button is drawn over the Library, when there is something to continue. */
    val showsContinueButton: Boolean,
) {
    /** The chrome of an unmeasured window, and the rule that decides it for a measured one. */
    public companion object {
        /** A phone: the bar, no sidebar of any kind and nothing that hides or floats. What a window is before it is measured. */
        public val Compact: ShellChrome =
            ShellChrome(
                sidebar = SidebarMode.None,
                showsTabBar = true,
                canSummonSidebar = false,
                barHidesOnScroll = false,
                showsContinueButton = false,
            )

        /**
         * The chrome for [layout] and [preference] in a window of [windowWidth] by [windowHeight], with [selected] in front.
         * The Continue Reading button belongs to the Library tab beside a tab bar, never beside a docked sidebar and never on
         * a Mac.
         */
        public fun of(
            layout: NavLayout,
            preference: SidebarPreference,
            isMac: Boolean,
            windowWidth: Double,
            windowHeight: Double,
            selected: AppTab,
            reduceMotion: Boolean = false,
        ): ShellChrome {
            val sidebar = SidebarLayout.mode(preference, isMac, windowWidth, windowHeight)
            val bar = sidebar != SidebarMode.Docked
            return ShellChrome(
                sidebar = sidebar,
                showsTabBar = bar,
                canSummonSidebar = sidebar == SidebarMode.Drawer,
                barHidesOnScroll = bar && layout.hideBarOnScroll && !reduceMotion,
                showsContinueButton = bar && layout.continueButton && selected == AppTab.Library,
            )
        }
    }
}
