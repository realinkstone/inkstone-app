package moe.boundless.core.model

/**
 * A genre or category a source lists in its own filter, from `getSearchTags()`. [id] is what the source reads back as
 * `includedTags` and [label] is what the reader sees. Never pass a label as an id.
 */
public data class SearchTag(
    val id: String,
    val label: String,
)
