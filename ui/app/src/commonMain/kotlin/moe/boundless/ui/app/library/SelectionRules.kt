package moe.boundless.ui.app.library

import androidx.compose.runtime.Immutable
import moe.boundless.feature.library.LibraryBulkProgress
import moe.boundless.feature.library.LibraryCard
import moe.boundless.feature.library.LibrarySelection

/** Which actions of the selection bar can be used now. Leaving selection mode is always allowed and is not listed. */
@Immutable
internal data class SelectionActions(
    val selectAll: Boolean,
    val invert: Boolean,
    val moveToCategory: Boolean,
    val migrate: Boolean,
    val markRead: Boolean,
    val markUnread: Boolean,
    val pin: Boolean,
    val remove: Boolean,
    /** Edit Details works on one title at a time. */
    val editDetails: Boolean = false,
)

/** The rules of the selection bar and of the cells that show it (design section 5.1). */
internal object SelectionRules {
    /**
     * The actions that are enabled. While a bulk action runs the whole bar is off (the holder would ignore a second one); picking
     * everything needs a card to pick, and the other actions need a title picked.
     */
    fun actions(
        selectedCount: Int,
        cardCount: Int,
        bulk: LibraryBulkProgress?,
    ): SelectionActions {
        val idle = bulk == null
        val picked = idle && selectedCount > 0
        val pickable = idle && cardCount > 0
        return SelectionActions(
            selectAll = pickable,
            invert = pickable,
            moveToCategory = picked,
            migrate = picked,
            markRead = picked,
            markUnread = picked,
            pin = picked,
            remove = picked,
            editDetails = idle && selectedCount == 1,
        )
    }

    /** True when the pin action would unpin: every picked title is pinned already, as the holder decides it. */
    fun pinUnpins(
        cards: List<LibraryCard>,
        selection: LibrarySelection,
    ): Boolean {
        if (selection.keys.isEmpty()) return false
        var picked = 0
        for (card in cards) {
            if (card.key !in selection.keys) continue
            if (!card.pinned) return false
            picked += 1
        }
        return picked > 0
    }

    /**
     * Whether the view should leave selection mode by itself: selection mode with nothing picked, which is what picking the last
     * title off, or inverting a full selection, leaves behind. The Flutter screen leaves it then, and back would otherwise skip a bar
     * that is still showing.
     */
    fun shouldLeave(selection: LibrarySelection): Boolean = selection.active && selection.keys.isEmpty()
}
