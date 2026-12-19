package moe.boundless.core.model

/** A source repository the reader has added, remembered by its normalized [url]. */
public data class SavedRepo(
    val url: String,
    val name: String,
)
