package moe.boundless.core.model.security

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating

/**
 * How the Source Safety controls see a title that is known only by its source id, its declared rating and its genres (a row of the
 * Library, a record of History): the settings of [rules] over the effective ratings of the installed sources. A title of a source that
 * is gone is judged by its own rating alone.
 *
 * Two lenses that see alike are equal, so a change of the installed list that moves no decision costs no refresh.
 */
public class SafetyLens private constructor(
    private val rules: ContentRules,
    /** Source id to its effective rating, only for sources that are not Safe: every other source reads as Safe. */
    private val sourceRatings: Map<String, SourceContentRating>,
) {
    /**
     * How a title of source [sourceId] that declared [declared] and carries [genres] ranks. Pass the title's [mangaId] when it is
     * known, so a rating the reader raised this one title to counts.
     */
    public fun safetyOf(
        sourceId: String,
        declared: ContentRating?,
        genres: List<String> = emptyList(),
        mangaId: String? = null,
    ): TitleSafety =
        effectiveTitleSafety(
            declared,
            sourceRatings[sourceId],
            genreFlagged = rules.parental.blocks(genres),
            titleOverride = titleOverride(sourceId, mangaId),
        )

    /** Whether [surface] hides the title. */
    public fun hides(
        surface: SafetySurface,
        sourceId: String,
        declared: ContentRating?,
        genres: List<String> = emptyList(),
        mangaId: String? = null,
    ): Boolean = rules.safety.hides(surface, safetyOf(sourceId, declared, genres, mangaId))

    /** Whether the Library hide (a hidden source, or Hide Mature or Unrestricted Titles) removes the title from the Library. */
    public fun hidesFromLibrary(
        sourceId: String,
        declared: ContentRating?,
        genres: List<String> = emptyList(),
        mangaId: String? = null,
    ): Boolean = rules.safety.isSourceHidden(sourceId) || rules.safety.libraryHides(safetyOf(sourceId, declared, genres, mangaId))

    private fun titleOverride(
        sourceId: String,
        mangaId: String?,
    ): TitleSafety? =
        if (mangaId == null || rules.titleRatings.isEmpty()) {
            null
        } else {
            rules.titleRatings["$sourceId:$mangaId"]?.let { TitleSafety.ofDeclared(it) }
        }

    /** True when the settings can hide anything on [surface], or from the Library when [surface] is null. */
    public fun canHide(surface: SafetySurface?): Boolean =
        if (surface == null) {
            rules.safety.hiddenSourceIds.isNotEmpty() || rules.safety.hideMatureFromLibrary || rules.safety.hideRestrictedFromLibrary
        } else {
            rules.safety.levelFor(surface) != SafetyHideLevel.Off
        }

    override fun equals(other: Any?): Boolean =
        other is SafetyLens &&
            rules.safety == other.rules.safety &&
            rules.parental.blockedKeywords == other.rules.parental.blockedKeywords &&
            rules.titleRatings == other.rules.titleRatings &&
            sourceRatings == other.sourceRatings

    override fun hashCode(): Int =
        ((rules.safety.hashCode() * HASH_PRIME + rules.parental.blockedKeywords.hashCode()) * HASH_PRIME + sourceRatings.hashCode()) *
            HASH_PRIME + rules.titleRatings.hashCode()

    /** Building lenses. */
    public companion object {
        private const val HASH_PRIME = 31

        /** The lens of [rules] over the [installed] sources. */
        public fun of(
            rules: ContentRules,
            installed: List<InstalledSource>,
        ): SafetyLens {
            val ratings = HashMap<String, SourceContentRating>()
            for (source in installed) {
                if (source.effectiveRating != SourceContentRating.Safe) ratings[source.id] = source.effectiveRating
            }
            return SafetyLens(rules, ratings)
        }

        /** A lens that sees everything as safe, with nothing hidden. */
        public val Plain: SafetyLens = SafetyLens(ContentRules(), emptyMap())
    }
}
