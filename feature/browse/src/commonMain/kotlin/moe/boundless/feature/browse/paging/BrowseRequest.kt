package moe.boundless.feature.browse.paging

import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchQuery

/**
 * What the source is asked, apart from the cursor. A change of any part starts the grid again from the first page, and the
 * pages of one run all carry the request they began with, so a cursor is never handed to a different question.
 */
internal data class BrowseRequest(
    val feed: String,
    val title: String?,
    val tagIds: List<String>,
    val medium: SourceMedium?,
    val excludedTagIds: List<String> = emptyList(),
    val sortId: String? = null,
) {
    /** The query for the page behind [cursor], or for the first page when it is null. */
    fun toQuery(cursor: String?): SourceSearchQuery =
        SourceSearchQuery(
            title = title,
            feed = feed,
            includedTagIds = tagIds,
            excludedTagIds = excludedTagIds,
            medium = medium,
            metadata = cursor,
            sortId = sortId,
        )
}
