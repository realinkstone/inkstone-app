package moe.boundless.feature.tracking.screen

import moe.boundless.core.model.tracking.TrackEntryPatch
import moe.boundless.core.model.tracking.TrackSearchResult
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.data.tracking.TrackChapter

/** What the reader and the page around the card tell it. */
public sealed interface TrackCardEvent {
    /**
     * The chapters of the title with what is read, whenever they change. Binding and marking read from them. [novel] says the title
     * is a novel, so a search lists the novels it finds first.
     */
    public data class Chapters(
        val chapters: List<TrackChapter>,
        val totalChapters: Int?,
        val novel: Boolean = false,
    ) : TrackCardEvent

    /** The databases' ids of the title, so Link All can bind every connected tracker at once. */
    public data class CrossIds(
        val ids: Map<TrackerId, String>,
    ) : TrackCardEvent

    /** Opens the search of [tracker], filled with [query] (the title). */
    public data class OpenSearch(
        val tracker: TrackerId,
        val query: String,
    ) : TrackCardEvent

    public data class Search(
        val query: String,
    ) : TrackCardEvent

    public data class Pick(
        val result: TrackSearchResult,
    ) : TrackCardEvent

    public data object CloseSearch : TrackCardEvent

    public data class OpenEditor(
        val tracker: TrackerId,
    ) : TrackCardEvent

    public data object CloseEditor : TrackCardEvent

    /** Edits status, progress, score or dates at [tracker]. */
    public data class Edit(
        val tracker: TrackerId,
        val patch: TrackEntryPatch,
    ) : TrackCardEvent

    public data class Unlink(
        val tracker: TrackerId,
    ) : TrackCardEvent

    public data class AskRemoval(
        val tracker: TrackerId,
    ) : TrackCardEvent

    public data object ConfirmRemoval : TrackCardEvent

    public data object DismissRemoval : TrackCardEvent

    public data object LinkAll : TrackCardEvent

    public data object Refresh : TrackCardEvent

    public data class OpenTrackerPage(
        val tracker: TrackerId,
    ) : TrackCardEvent

    public data class MessageShown(
        val id: Long,
    ) : TrackCardEvent

    public data class NavHandled(
        val id: Long,
    ) : TrackCardEvent
}
