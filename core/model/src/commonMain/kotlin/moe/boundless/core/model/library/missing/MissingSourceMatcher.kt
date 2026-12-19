package moe.boundless.core.model.library.missing

import moe.boundless.core.model.SourceListing

/** How a source found in a repository stands to the missing one. */
public enum class MatchKind {
    /** The same source id: installing it makes the saved titles work again, with nothing to migrate. */
    SameSource,

    /** Another id with the same name: the titles have to be migrated to it. */
    Replacement,
}

/** One source a saved repository lists, with the repository it came from. */
public data class RepoSource(
    val repoUrl: String,
    val repoName: String,
    val listing: SourceListing,
)

/** The source a repository offers for a missing one. */
public data class MissingSourceMatch(
    val kind: MatchKind,
    val sourceId: String,
    val sourceName: String,
    val repoUrl: String,
    val repoName: String,
    val version: String,
)

/**
 * Finds the source a repository offers for a source the Library has titles of and the device lacks (a new device, a removed source).
 * No source or repository is named here: the answer comes only from the repositories the reader saved.
 */
public object MissingSourceMatcher {
    private const val MIN_NAME_LENGTH = 3

    /**
     * The same id first, in the order of [candidates]; else a source of another id whose name is the same once case, spacing and
     * punctuation are folded. A name under three letters never matches, and nothing is guessed beyond that. Null for none.
     */
    public fun match(
        missingId: String,
        missingLabel: String,
        candidates: List<RepoSource>,
    ): MissingSourceMatch? {
        val id = missingId.trim().lowercase()
        candidates
            .firstOrNull {
                it.listing.id
                    .trim()
                    .lowercase() == id
            }?.let { return it.toMatch(MatchKind.SameSource) }
        val name = nameKey(missingLabel)
        if (name.length < MIN_NAME_LENGTH || name == nameKey(missingId)) return null
        return candidates.firstOrNull { nameKey(it.listing.name) == name }?.toMatch(MatchKind.Replacement)
    }

    /** The name as letters and digits only, lower case. */
    internal fun nameKey(text: String): String = text.lowercase().filter { it.isLetterOrDigit() }

    private fun RepoSource.toMatch(kind: MatchKind): MissingSourceMatch =
        MissingSourceMatch(
            kind = kind,
            sourceId = listing.id,
            sourceName = listing.name,
            repoUrl = repoUrl,
            repoName = repoName,
            version = listing.version,
        )
}
