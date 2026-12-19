package moe.boundless.ui.app.library

import moe.boundless.feature.library.ContinueCard
import moe.boundless.feature.library.LibraryCard
import moe.boundless.feature.library.LibraryEvent

/** What a touch on a cover sends. The holder does the work; the view only picks the event. */
internal object TapRules {
    /** A tap: picks or unpicks while selecting, reveals a hidden cover, opens a shown one. */
    fun tap(
        card: LibraryCard,
        selecting: Boolean,
    ): LibraryEvent =
        when {
            selecting -> LibraryEvent.ToggleSelected(card.key)
            card.coverBlurred -> LibraryEvent.RevealCover(card.key)
            else -> LibraryEvent.OpenTitle(card.key)
        }

    /** A long press starts selection with this title, or picks it when selecting already (the holder decides which). */
    fun longPress(card: LibraryCard): LibraryEvent = LibraryEvent.StartSelection(card.key)

    /** A tap on the Continue rail: reveals a hidden cover, resumes a shown one. */
    fun tapContinue(card: ContinueCard): LibraryEvent =
        if (card.coverBlurred) LibraryEvent.RevealCover(card.key) else LibraryEvent.Resume(card.key)
}
