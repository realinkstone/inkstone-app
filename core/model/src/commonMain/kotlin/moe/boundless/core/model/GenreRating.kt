package moe.boundless.core.model

/**
 * The rating a title's genres put on it: [ContentRating.Restricted] for a genre that names adult content, [ContentRating.Mature]
 * for a suggestive one, null for any other. A source need not send `ageRating` for this to work, and one that does is raised
 * to the higher of the two, never lowered.
 *
 * A genre counts only when its whole label is one of the lists below, after case, spacing and a trailing plus are ignored. A
 * word inside a longer label does not: "Young Adult" and "Adult Cast" say nothing about content. The lists are the labels sites
 * use in the languages the catalog covers, the same words the generated extensions have rated details by. Nothing here
 * rates by a source's name or by its title: a source that sends no genre for a title leaves it as it came.
 */
public fun contentRatingFromGenres(genres: Collection<String>): ContentRating? {
    var rating: ContentRating? = null
    for (genre in genres) {
        when (genreRating(genre)) {
            ContentRating.Restricted -> return ContentRating.Restricted
            ContentRating.Mature -> rating = ContentRating.Mature
            else -> Unit
        }
    }
    return rating
}

/** The rating one genre label puts on a title, or null when it puts none. */
public fun genreRating(genre: String): ContentRating? {
    val label = foldLabel(genre)
    return when {
        label.isEmpty() -> null
        label in RESTRICTED_LABELS -> ContentRating.Restricted
        label in MATURE_LABELS -> ContentRating.Mature
        else -> null
    }
}

// Lower case, every kind of white space one space, edges trimmed.
private fun foldLabel(genre: String): String {
    val out = StringBuilder(genre.length)
    var gap = false
    for (c in genre.lowercase()) {
        if (c.isWhitespace()) {
            gap = out.isNotEmpty()
        } else {
            if (gap) out.append(' ')
            gap = false
            out.append(c)
        }
    }
    return out.toString()
}

// Adult content. Accented and plain spellings are both listed, so no accent folding is needed.
private val RESTRICTED_LABELS: Set<String> =
    setOf(
        "adult",
        "adults",
        "adulto",
        "adultos",
        "adulte",
        "adultes",
        "adult drama",
        "adult content",
        "hentai",
        "smut",
        "erotica",
        "erotico",
        "erótico",
        "erotique",
        "érotique",
        "erotik",
        "erotic",
        "explicit sex",
        "sexual content",
        "sex slavery",
        "sexy kahani",
        "rape",
        "incest",
        "nsfw",
        "18",
        "18+",
        "+18",
        "+18+",
        "r18",
        "r-18",
        "r 18",
        "ecchi 18",
        "mature romance",
        "sin censura",
        "uncensored",
        "dewasa",
        "yetişkin",
        "yetiskin",
        "người lớn",
        "nguoi lon",
        "ผู้ใหญ่",
        "بالغين",
        "للبالغين",
    )

// Suggestive content, one step below.
private val MATURE_LABELS: Set<String> =
    setOf(
        "mature",
        "maduro",
        "madura",
        "maduros",
        "ecchi",
        "borderline h",
        "nudity",
        "sex work",
        "gore",
        "olgun",
        "dewasa muda",
        "trưởng thành",
        "truong thanh",
        "ناضج",
        "ايتشي",
        "أيتشي",
        "إيتشي",
        "اتشي",
    )
