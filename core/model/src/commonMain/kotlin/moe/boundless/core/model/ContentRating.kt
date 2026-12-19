package moe.boundless.core.model

/**
 * How mature one title is, as the source declared it. Not the same as [SourceContentRating], which rates a whole
 * source. A title with no declared rating is [Unknown], which downstream gating treats as "decide by genre".
 */
public enum class ContentRating {
    Unknown,
    Mature,
    Restricted,
}

private const val RESTRICTED_MINIMUM_AGE = 18.0
private const val MATURE_MINIMUM_AGE = 16.0

/**
 * Maps a source's declared minimum age in years onto [ContentRating]. Null stays null instead of becoming [ContentRating.Unknown]:
 * nothing here should invent a rating a source never sent. An age below the mature threshold is also null.
 */
public fun contentRatingFromMinimumAge(age: Double?): ContentRating? =
    when {
        age == null -> null
        age >= RESTRICTED_MINIMUM_AGE -> ContentRating.Restricted
        age >= MATURE_MINIMUM_AGE -> ContentRating.Mature
        else -> null
    }
