package moe.boundless.ui.app.library

/**
 * When the Library takes the back press itself (design section 12.6, owner rule 5).
 *
 * The host runs the most recently registered enabled handler first, and the screen's search handler is registered after its selection
 * handler, so the two must never both be on: the rule would then depend on registration order. They are exclusive by construction. The
 * selection handler is on while titles are picked and the screen has the press, the search handler while the field is open, nothing is
 * picked and the screen has the press. A press the host owns (the sidebar open on Android) reaches the host's own handler, which closes
 * it. Neither rule reads Confirm Before Exiting.
 */
public object LibraryBackRule {
    /**
     * True when titles are selected and the screen has the press. It does not read Confirm Before Exiting: with that switch off the
     * host's handler is disabled and the system would leave the app, so the Library has to clear the selection whatever the switch says.
     */
    public fun selectionClears(
        selectedCount: Int,
        enabled: Boolean,
    ): Boolean = selectedCount > 0 && enabled

    /**
     * True when an open search field takes the press and closes. The field is hidden while the selection bar replaces the top bar, so
     * a press then belongs to the selection ([selectionActive] covers the moment before an empty selection is left). The press also
     * belongs to the host while it holds it. The field closes on the next press once both are done.
     */
    public fun searchCloses(
        searchOpen: Boolean,
        selectionActive: Boolean,
        enabled: Boolean,
    ): Boolean = searchOpen && !selectionActive && enabled
}
