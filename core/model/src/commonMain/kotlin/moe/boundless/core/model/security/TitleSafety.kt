package moe.boundless.core.model.security

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SourceContentRating

/** How a title ranks for the Source Safety controls: safe, then mature, then restricted (shown as Unrestricted). Ordered by severity. */
public enum class TitleSafety(
    /** The word the pages use for it. */
    public val label: String,
    public val storedName: String,
) {
    Safe("Safe", "safe"),
    Mature("Mature", "mature"),
    Restricted("Unrestricted", "restricted"),
    ;

    /** Whether this ranks at or above [other]. */
    public fun atLeast(other: TitleSafety): Boolean = ordinal >= other.ordinal

    /** Building them. */
    public companion object {
        /** The safety stored as [name], or [fallback]. */
        public fun of(
            name: String?,
            fallback: TitleSafety = Safe,
        ): TitleSafety = entries.firstOrNull { it.storedName == name } ?: fallback

        /** A title's declared rating as a safety; unknown or missing counts as safe. */
        public fun ofDeclared(rating: ContentRating?): TitleSafety =
            when (rating) {
                ContentRating.Mature -> Mature
                ContentRating.Restricted -> Restricted
                else -> Safe
            }

        /** A source's effective rating, which includes the reader's own override, as a safety. */
        public fun ofSource(rating: SourceContentRating?): TitleSafety =
            when (rating) {
                SourceContentRating.Mature -> Mature
                SourceContentRating.Restricted -> Restricted
                else -> Safe
            }
    }
}

private fun maxOf(
    a: TitleSafety,
    b: TitleSafety,
): TitleSafety = if (a.ordinal >= b.ordinal) a else b

/**
 * The strictest of the inputs: the title's declared rating, its source's rating, a genre rule match (a floor of Mature) and the
 * reader's override for the one title. An override can only raise safety, never lower it, so none lifts a floor or a Parental
 * Controls block.
 */
public fun effectiveTitleSafety(
    declared: ContentRating? = null,
    sourceRating: SourceContentRating? = null,
    genreFlagged: Boolean = false,
    titleOverride: TitleSafety? = null,
): TitleSafety {
    var safety = maxOf(TitleSafety.ofDeclared(declared), TitleSafety.ofSource(sourceRating))
    if (genreFlagged) safety = maxOf(safety, TitleSafety.Mature)
    if (titleOverride != null) safety = maxOf(safety, titleOverride)
    return safety
}

/** How much a Source Safety control hides, from nothing up to everything rated Mature or Unrestricted. [storedName] is the Flutter name. */
public enum class SafetyHideLevel(
    public val storedName: String,
) {
    Off("off"),
    Restricted("restricted"),
    MatureAndRestricted("matureAndRestricted"),
    ;

    /** Whether a title of [safety] is hidden by a control set to this level. */
    public fun hides(safety: TitleSafety): Boolean =
        when (this) {
            Off -> false
            Restricted -> safety == TitleSafety.Restricted
            MatureAndRestricted -> safety != TitleSafety.Safe
        }

    /** Building them. */
    public companion object {
        /** The level stored as [name], or [fallback]. */
        public fun of(
            name: String?,
            fallback: SafetyHideLevel = Off,
        ): SafetyHideLevel = entries.firstOrNull { it.storedName == name } ?: fallback
    }
}
