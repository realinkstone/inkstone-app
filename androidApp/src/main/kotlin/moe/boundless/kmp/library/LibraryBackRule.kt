package moe.boundless.kmp.library

/**
 * When the Library takes the back press itself (design section 12.6, owner rule 5).
 *
 * Compose runs the most recently registered enabled handler first, and the screen's search handler is registered after the
 * route's selection handler, so the two must never both be on: the rule would then depend on registration order. They are
 * exclusive by construction. The selection handler is on while titles are picked and the sidebar is closed, the search handler
 * while the field is open, nothing is picked and the sidebar is closed. A press with the sidebar open reaches the shell's own
 * handler, which closes it. Neither rule reads Confirm Before Exiting.
 */
internal object LibraryBackRule {
    /**
     * True when titles are selected and the summoned sidebar is not open. It does not read Confirm Before Exiting: with that
     * switch off the scaffold's handler is disabled and the system would leave the app, so the Library has to clear the selection
     * whatever the switch says. While the sidebar is open the scaffold's handler closes it first, and the next press reaches this.
     */
    fun enabled(
        selectedCount: Int,
        sidebarOpen: Boolean,
    ): Boolean = selectedCount > 0 && !sidebarOpen

    /**
     * True when an open search field takes the press and closes. The field is hidden while the selection bar replaces the top
     * bar, so a press then belongs to the selection ([selectionActive] covers the moment before an empty selection is left). The
     * press also belongs to the sidebar while that is open. The field closes on the next press once both are done.
     */
    fun searchCloses(
        searchOpen: Boolean,
        selectionActive: Boolean,
        sidebarOpen: Boolean,
    ): Boolean = searchOpen && !selectionActive && !sidebarOpen
}
