package moe.boundless.core.model

/** A search or browse request to one source. */
public data class SourceSearchQuery(
    /** Free text. Null or empty browses [feed] without a search. */
    val title: String? = null,
    /** Which of the source's [SourceFeed]s to list. */
    val feed: String = DEFAULT_FEED,
    /** The source's own tag ids, taken from its tag picker, never display names. */
    val includedTagIds: List<String> = emptyList(),
    /** Tag ids to leave out, sent as `excludedTags`. A source that does not read them ignores them, so the app also hides what it can tell. */
    val excludedTagIds: List<String> = emptyList(),
    /** Only meaningful to a source whose medium is [SourceMedium.Both]: which of its two catalogs to query. */
    val medium: SourceMedium? = null,
    /** The paging state from the previous [SourceSearchPage.metadata], passed back untouched for the next page. */
    val metadata: String? = null,
    /** One of the source's own [SortOption] ids, sent as `sortId`. Null leaves the order to the source. */
    val sortId: String? = null,
) {
    public companion object {
        public const val DEFAULT_FEED: String = "recent"
    }
}

/** One page of results. */
public data class SourceSearchPage(
    val results: List<SourceManga>,
    /** Opaque paging state as JSON text. Hand it back in [SourceSearchQuery.metadata] to get the next page. */
    val metadata: String?,
)

/** An order a source can list its catalog in, from its `getSortOptions()`. */
public data class SortOption(
    val id: String,
    val label: String,
)
