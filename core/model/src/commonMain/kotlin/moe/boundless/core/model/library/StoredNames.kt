package moe.boundless.core.model.library

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SourceMedium

/**
 * The text the library tables hold for a rating and a medium: the lower case name. The Flutter backup writes a rating as
 * `mature` (Dart's `name`), so the importer copies the text and the Type filter's SQL compares `'novel'` and `'both'`. Every
 * writer and reader of those columns goes through here, so the two cannot drift.
 */
public object StoredNames {
    /** The stored text of [rating], or null for no rating. */
    public fun of(rating: ContentRating?): String? = rating?.name?.lowercase()

    /** The rating stored as [stored], ignoring case, or null for no text and for a text this build does not know. */
    public fun ratingOf(stored: String?): ContentRating? = ContentRating.entries.firstOrNull { it.name.equals(stored, ignoreCase = true) }

    /** The stored text of [medium], or null for an unknown medium. */
    public fun of(medium: SourceMedium?): String? = medium?.name?.lowercase()

    /** The medium stored as [stored], ignoring case, or null for no text and for a text this build does not know. */
    public fun mediumOf(stored: String?): SourceMedium? = SourceMedium.entries.firstOrNull { it.name.equals(stored, ignoreCase = true) }
}
