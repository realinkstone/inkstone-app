package moe.boundless.feature.browse.shelves

import moe.boundless.core.common.ScreenError
import moe.boundless.feature.browse.BrowseSourceItem
import moe.boundless.feature.browse.TitleCard

/** Where one source's shelf stands. */
public sealed interface ShelfPhase {
    /** Not asked yet: the shelf has not come into view, and a source nobody scrolls to is never asked. */
    public data object Waiting : ShelfPhase

    /** The lead feed is on its way. */
    public data object Loading : ShelfPhase

    /** The restricted content lock closes the source: the shelf says so and opening it explains. */
    public data object Locked : ShelfPhase

    /** The feed came back with nothing, or only titles the rules hide. */
    public data object Empty : ShelfPhase

    /** Asking failed. The shelf offers Retry. */
    public data class Failed(
        val error: ScreenError,
    ) : ShelfPhase

    /** The titles the rules show, in the order the source gave them. */
    public data class Ready(
        val items: List<TitleCard>,
    ) : ShelfPhase
}

/** One source's shelf: who it is, which of its feeds it shows, and the titles. */
public data class SourceShelf(
    val source: BrowseSourceItem,
    /** The name of the feed the shelf shows, or null for a source that declares none. */
    val feedName: String?,
    val phase: ShelfPhase,
)

/** The Search tab before anything is typed: a shelf for every enabled source, in the reader's order. */
public data class SourceShelvesUiState(
    val shelves: List<SourceShelf> = emptyList(),
    val isLoaded: Boolean = false,
)

public sealed interface SourceShelvesEvent {
    /** The shelf of [sourceId] came into view: ask for it if it has not been asked. */
    public data class Show(
        val sourceId: String,
    ) : SourceShelvesEvent

    /** Asks the shelf of [sourceId] again after it failed. */
    public data class Retry(
        val sourceId: String,
    ) : SourceShelvesEvent

    /** The reader tapped a blurred cover to show it. */
    public data class Reveal(
        val sourceId: String,
        val mangaId: String,
    ) : SourceShelvesEvent

    /** Asks every shelf that was shown again, as a pull to refresh does. */
    public data object Refresh : SourceShelvesEvent
}
