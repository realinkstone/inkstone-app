package moe.boundless.feature.series.metadata

import moe.boundless.data.metadata.SeriesMetadata

/** What the "About this series" card shows: what the databases know about the title, found by its name. */
public data class MetadataUiState(
    /** A lookup is running. */
    val isLoading: Boolean = false,
    /** The record found, or null while none is or when no database has one by that name. */
    val record: SeriesMetadata? = null,
    /** A lookup has finished, so a null [record] means "no database knows this title" and the card stays out of the way. */
    val searched: Boolean = false,
    /** Why the last lookup failed, in plain words. A failure leaves the page as it was. */
    val error: String? = null,
    /** Spoiler tags are hidden until the reader asks. */
    val showSpoilers: Boolean = false,
    /** The record laid out as the Info page's sections, or null while there is none. */
    val sections: InfoSections? = null,
    /** The folding parts the reader opened with More. */
    val expanded: Set<InfoPart> = emptySet(),
)

/** What the reader and the page can do about the card. */
public sealed interface MetadataEvent {
    /** Looks the title up. [titles] is the source's title first, then any other names; asking again for the same names does nothing. */
    public data class Load(
        val titles: List<String>,
        val novel: Boolean,
    ) : MetadataEvent

    /** Tries again after a failure. */
    public data object Retry : MetadataEvent

    public data object ToggleSpoilers : MetadataEvent

    /** Opens or folds a part with More or Less. */
    public data class ToggleExpanded(
        val part: InfoPart,
    ) : MetadataEvent
}
