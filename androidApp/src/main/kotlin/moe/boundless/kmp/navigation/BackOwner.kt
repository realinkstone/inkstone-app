package moe.boundless.kmp.navigation

import moe.boundless.kmp.library.LibraryBackRule

/**
 * Whether the scaffold's back handler is on (design 12.6): while the summoned sidebar is open, so back closes it, and while Confirm
 * Before Exiting is on, so back asks and then leaves. With neither the handler is off and the system leaves the app at once.
 */
internal fun scaffoldEnabled(
    sidebarOpen: Boolean,
    confirmExit: Boolean,
): Boolean = sidebarOpen || confirmExit

/**
 * Which handler takes a press of back while the tabs are in front. The scaffold does not know the selection, so the shell never
 * asks this at run time: it exists so the order of the two handlers is written down once and tested. The order is the Flutter one,
 * the sidebar first, then a screen that holds the press, then the question.
 */
internal enum class BackOwner {
    /** The Library's handler: titles are selected and the sidebar is closed. It clears the selection and asks nothing. */
    Library,

    /** The scaffold's handler: it closes the sidebar, or asks the exit question, or leaves. */
    Scaffold,

    /** Neither handler is on and the system leaves the app. */
    System,
    ;

    /** The rule that picks the owner. */
    companion object {
        /**
         * Compose runs the most recently added enabled handler first and the Library's is added inside the scaffold's, so the
         * Library's goes first when it is on. It is off while the sidebar is open, which is how the sidebar closes before the
         * selection clears.
         */
        fun of(
            sidebarOpen: Boolean,
            confirmExit: Boolean,
            selectedCount: Int,
        ): BackOwner =
            when {
                LibraryBackRule.enabled(selectedCount, sidebarOpen) -> Library
                scaffoldEnabled(sidebarOpen, confirmExit) -> Scaffold
                else -> System
            }
    }
}
