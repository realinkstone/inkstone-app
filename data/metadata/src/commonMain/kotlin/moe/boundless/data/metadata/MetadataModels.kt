package moe.boundless.data.metadata

/** A score some site gives the series, with what it is out of. [display] is how the site writes it. */
public data class MetaScore(
    val site: String,
    val value: Double,
    val outOf: Int,
    val display: String,
    val votes: Int? = null,
)

/** A genre or tag. A spoiler tag is hidden until the reader asks. */
public data class MetaTag(
    val name: String,
    val isGenre: Boolean,
    val spoiler: Boolean,
)

/** A link out: where to read it, buy it, or learn more. [kind] is `read`, `buy`, `publisher` or `info`. */
public data class MetaLink(
    val label: String,
    val url: String,
    val kind: String,
)

/** [url] when it is an http or https link, else null: other schemes (`javascript:`, `file:`, app schemes) are never opened. */
internal fun webLinkOrNull(url: String): String? {
    val trimmed = url.trim()
    val lower = trimmed.lowercase()
    val rest =
        when {
            lower.startsWith("https://") -> trimmed.length - "https://".length
            lower.startsWith("http://") -> trimmed.length - "http://".length
            else -> 0
        }
    return if (rest > 0) trimmed else null
}

/** A person or character with what they did or are: `Story`, `Main`. */
public data class MetaPerson(
    val name: String,
    val role: String,
    /** Their photo, or null when the database has none. */
    val imageUrl: String? = null,
)

/** One bar of a breakdown: a label (a score, or what a reader does with the title) and how many readers it counts. */
public data class MetaBucket(
    val label: String,
    val count: Int,
)

/** A series related to the one on the page: a sequel, a spin-off, or one its readers also like. */
public data class RelatedSeries(
    val id: Int,
    val title: String,
    val type: String?,
    val year: String?,
    /** How it relates (`Sequel`, `Spin-off`...), or null for a readers-also-like entry. */
    val relation: String?,
    /** How many readers have both, for a readers-also-like entry. */
    val sharedReaders: Int?,
    /** The cover to show beside the title, or null. */
    val coverUrl: String? = null,
)

/** What the databases say about one series. Anything a database does not know is null or empty, never a guess. */
public data class SeriesMetadata(
    val id: Int,
    val title: String,
    val nativeTitle: String?,
    val alternateTitles: List<String>,
    val type: String?,
    val status: String?,
    val originalLanguage: String?,
    val contentRating: String?,
    val synopsis: String?,
    val startDate: String?,
    val endDate: String?,
    val totalChapters: Int?,
    val totalVolumes: Int?,
    val licensedInEnglish: Boolean?,
    val publishers: List<String>,
    val tags: List<MetaTag>,
    val scores: List<MetaScore>,
    val popularityRank: Int?,
    val authors: List<String>,
    val artists: List<String>,
    val links: List<MetaLink>,
    /** The series' page on MangaBaka. */
    val url: String?,
    val provider: String = "MangaBaka",
    val relations: List<RelatedSeries> = emptyList(),
    val alsoLike: List<RelatedSeries> = emptyList(),
    /** The databases this record was read from, in the order they were asked. */
    val sources: List<String> = listOf("MangaBaka"),
    /** Where it ranks, such as `#12 Highest Rated All Time`. */
    val rankings: List<String> = emptyList(),
    /** The staff beyond the story and art, with their roles. */
    val staff: List<MetaPerson> = emptyList(),
    val characters: List<MetaPerson> = emptyList(),
    val bannerUrl: String? = null,
    /** How many readers have marked it a favourite, or null. */
    val favourites: Int? = null,
    /** How many readers have it on a list, or null. */
    val readers: Int? = null,
    /** How many readers gave each score, lowest score first. Empty when no database says. */
    val scoreDistribution: List<MetaBucket> = emptyList(),
    /** What readers do with it: reading, planning, completed and the rest, with their counts. Empty when no database says. */
    val listDistribution: List<MetaBucket> = emptyList(),
    /** The status the second database gave, such as `On hiatus`, when it differs from [status]. */
    val trackerStatus: String? = null,
) {
    val genres: List<String> get() = tags.filter { it.isGenre && !it.spoiler }.map { it.name }
}

/** A search hit: enough to decide whether it is the title being asked about. */
internal data class MatchCandidate(
    val id: Int,
    val titles: List<String>,
)
