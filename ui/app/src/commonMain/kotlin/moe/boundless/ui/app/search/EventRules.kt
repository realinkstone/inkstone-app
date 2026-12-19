package moe.boundless.ui.app.search

import moe.boundless.feature.search.LibrarySuggestion
import moe.boundless.feature.search.SearchEvent

/** One line of the menu of a result. */
internal enum class ResultAction {
    /** Opens the title. */
    Open,

    /** Shows a cover the content settings blur. */
    Reveal,

    /** Saves the title to the library. */
    Add,

    /** Takes the title out of the library. */
    Remove,

    /** Copies the title. */
    Copy,
}

/** The event each touch of the Search tab sends. The holder decides what it means; the view only maps the touch. */
internal object EventRules {
    /**
     * The lines of the menu of a result, in order. A hidden cover offers to be shown first and nothing that saves it; a saved title
     * offers to leave the library and any other to join it, when the host [canSave]; copying is offered where the host [canCopy].
     */
    fun menuOf(
        hidden: Boolean,
        saved: Boolean,
        canSave: Boolean,
        canCopy: Boolean,
    ): List<ResultAction> =
        buildList {
            add(if (hidden) ResultAction.Reveal else ResultAction.Open)
            if (!hidden && canSave) add(if (saved) ResultAction.Remove else ResultAction.Add)
            if (canCopy) add(ResultAction.Copy)
        }

    /** A tap on a result: a blurred cover is shown first, a shown one is opened. */
    fun cardTap(item: SearchGridItem.Card): SearchEvent =
        if (item.card.coverBlurred) {
            SearchEvent.RevealCover(item.sourceId, item.card.mangaId)
        } else {
            SearchEvent.OpenTitle(item.sourceId, item.card.mangaId)
        }

    /** A tap on a saved search: it runs now and is saved whether or not it finds anything. */
    fun recentTap(query: String): SearchEvent = SearchEvent.Submit(query)

    /** A tap on a suggested saved title. */
    fun suggestionTap(suggestion: LibrarySuggestion): SearchEvent = SearchEvent.OpenSuggestion(suggestion.series)

    /** A tap on a source's header. */
    fun headerTap(item: SearchGridItem.Header): SearchEvent = SearchEvent.OpenSource(item.section.sourceId)

    /**
     * Whether the field takes the holder's query: another page asked for a search ([asked] went past the [taken] the field last
     * followed), so the text is not the reader's typing. A holder that started over (a lower count) is not followed.
     */
    fun fieldTakesQuery(
        asked: Int,
        taken: Int,
    ): Boolean = asked > taken
}
