package moe.boundless.feature.series.metadata

import moe.boundless.data.metadata.MetaBucket
import moe.boundless.data.metadata.MetaLink
import moe.boundless.data.metadata.MetaPerson
import moe.boundless.data.metadata.MetaScore
import moe.boundless.data.metadata.SeriesMetadata

/** The parts of the Info page that fold: they show a few lines and a More button opens the rest. */
public enum class InfoPart {
    Details,
    AltTitles,
    Tags,
}

/** How many lines of each folding part show before More. */
public object InfoCollapse {
    /** Fact rows in the Details grid. */
    public const val DETAILS: Int = 6

    /** Alternate titles. */
    public const val ALT_TITLES: Int = 3

    /** Tag chips, the genres counted. */
    public const val TAGS: Int = 14
}

/** One site's score as a cell of the Scores card: the site, the number big, what it is out of, how many readers gave it, and a link. */
public data class ScoreTile(
    val site: String,
    /** The score as the site writes it, such as `87` or `6.43`. */
    val display: String,
    /** What it is out of, such as `/ 100`, or null when the site gave no scale. */
    val outOf: String?,
    /** `12,400 ratings`, or null when the site gave no count. */
    val votes: String?,
    /** The site's page for the title, or null when it is not known. */
    val url: String? = null,
)

/** One bar of the score histogram: the score, how many readers gave it, and 0 to 1 against the tallest bar. */
public data class BreakdownBar(
    val label: String,
    val count: Int,
    val fraction: Float,
)

/** One part of what readers do with the title (reading, planning, dropped): its count and its share of all of them, 0 to 1. */
public data class BreakdownSlice(
    val label: String,
    val count: Int,
    val share: Float,
)

/** What opens under the scores with Breakdown: how readers scored it, what they do with it and how many care. */
public data class ScoreBreakdown(
    val bars: List<BreakdownBar>,
    val lists: List<BreakdownSlice>,
    /** Favourites and readers, as labelled facts. */
    val facts: List<DetailRow>,
    /** The database the bars and the lists came from, such as `AniList`, or null when none is named. */
    val source: String? = null,
)

/** How many cells of the Scores card sit side by side. */
public object ScoreGridRules {
    /**
     * The columns for [count] cells that each need [cell] of the [width]: as many as fit, balanced so rows differ by at most one cell
     * (four cells that fit three across go two and two). One column means the cells stack as label and value rows.
     */
    public fun columns(
        count: Int,
        width: Float,
        cell: Float,
    ): Int {
        if (count <= 1) return 1
        val fit = maxOf(1, (width / cell).toInt())
        if (fit >= count) return count
        if (fit == 1) return 1
        val rows = (count + fit - 1) / fit
        return (count + rows - 1) / rows
    }
}

/** The characters of one role, such as the main ones. */
public data class CharacterGroup(
    val title: String,
    val people: List<MetaPerson>,
)

/** One labelled fact of the Details grid. */
public data class DetailRow(
    val label: String,
    val value: String,
)

/** A genre or tag chip. */
public data class TagChip(
    val name: String,
    val spoiler: Boolean,
    val genre: Boolean,
)

/** Everything the Info page's database sections show, worked out once so Android and Apple draw the same thing. */
public data class InfoSections(
    val scores: List<ScoreTile>,
    /** Where the title ranks, such as `#12 Highest Rated All Time`, and its popularity rank. */
    val ranks: List<String>,
    val details: List<DetailRow>,
    val altTitles: List<String>,
    val tags: List<TagChip>,
    /** Whether some tags are spoilers, so the page offers the switch. */
    val hasSpoilerTags: Boolean,
    /** The databases the record was read from, such as `MangaBaka and AniList`. */
    val credits: String,
    /** The page of the title on the main database, and its name. */
    val pageUrl: String?,
    val provider: String,
    /** Where to read or buy it. */
    val links: List<MetaLink>,
    /** What opens under the scores, or null when no database gave a breakdown. */
    val breakdown: ScoreBreakdown? = null,
    /** The main characters, then the supporting ones. A role with none is left out. */
    val characters: List<CharacterGroup> = emptyList(),
) {
    /** True when there is nothing to show in any section. */
    val isEmpty: Boolean
        get() =
            scores.isEmpty() && ranks.isEmpty() && details.isEmpty() && altTitles.isEmpty() && tags.isEmpty() && links.isEmpty() &&
                characters.isEmpty()
}

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
private const val THOUSAND = 1_000
private const val MILLION = 1_000_000
private const val YEAR_DIGITS = 4

/** Works out the sections of [record]. A spoiler tag is left out unless [showSpoilers]. Nothing a database did not say is made up. */
public fun buildInfoSections(
    record: SeriesMetadata,
    showSpoilers: Boolean,
): InfoSections =
    InfoSections(
        scores = record.scores.map { scoreTile(it, record) },
        ranks = (record.rankings + listOfNotNull(record.popularityRank?.let { "Popularity rank #$it" })).distinct(),
        details = detailRows(record),
        altTitles = altTitles(record),
        tags = tagChips(record, showSpoilers),
        hasSpoilerTags = record.tags.any { it.spoiler },
        credits = joinNames(record.sources),
        pageUrl = record.url,
        provider = record.provider,
        links = record.links,
        breakdown = breakdownOf(record),
        characters = characterGroups(record),
    )

private fun scoreTile(
    score: MetaScore,
    record: SeriesMetadata,
): ScoreTile =
    ScoreTile(
        site = score.site,
        display = score.display,
        outOf = score.outOf.takeIf { it > 0 }?.let { "/ $it" },
        votes = score.votes?.let { "${groupDigits(it)} ${if (it == 1) "rating" else "ratings"}" },
        url = siteUrl(record, score.site),
    )

// The database's own page for the title: the record's page for the main database, else a link the record names for the site.
private fun siteUrl(
    record: SeriesMetadata,
    site: String,
): String? =
    if (site.equals(record.provider, ignoreCase = true)) {
        record.url
    } else {
        record.links.firstOrNull { it.kind == "info" && it.label.equals(site, ignoreCase = true) }?.url
    }

/** [count] with a comma between each three digits: `12400` is `12,400`. */
internal fun groupDigits(count: Int): String {
    val digits = count.toString()
    val sign = if (digits.startsWith("-")) "-" else ""
    val body = digits.removePrefix("-")
    return sign +
        body
            .reversed()
            .chunked(DIGIT_GROUP)
            .joinToString(",")
            .reversed()
}

private const val DIGIT_GROUP = 3

// A database that counts readers per score may leave out the scores nobody gave. The chart reads better with every step of the
// scale in it (10 to 100 in tens, or 1 to 10), the empty ones showing as an empty bar.
private fun filledScores(buckets: List<MetaBucket>): List<MetaBucket> {
    val scores = buckets.map { it.label.toIntOrNull() ?: return buckets }
    if (scores.isEmpty()) return buckets
    val step = if (scores.all { it % SCORE_STEP == 0 }) SCORE_STEP else 1
    val last = if (step == SCORE_STEP) SCORE_TOP else SCORE_STEP
    if (scores.any { it < step || it > last }) return buckets
    val counts = buckets.associate { it.label.toInt() to it.count }
    return (step..last step step).map { MetaBucket(it.toString(), counts[it] ?: 0) }
}

private const val SCORE_STEP = 10
private const val SCORE_TOP = 100

private fun breakdownOf(record: SeriesMetadata): ScoreBreakdown? {
    val tallest = record.scoreDistribution.maxOfOrNull(MetaBucket::count) ?: 0
    val bars =
        if (tallest > 0) {
            filledScores(record.scoreDistribution).map { BreakdownBar(it.label, it.count, (it.count.toFloat() / tallest).coerceIn(0f, 1f)) }
        } else {
            emptyList()
        }
    val total = record.listDistribution.sumOf(MetaBucket::count)
    val lists =
        if (total > 0) record.listDistribution.map { BreakdownSlice(it.label, it.count, it.count.toFloat() / total) } else emptyList()
    val facts =
        listOfNotNull(
            record.favourites?.let { DetailRow("Favourites", compact(it)) },
            record.readers?.let { DetailRow("On lists", compact(it)) },
        )
    val source = if ("AniList" in record.sources && (bars.isNotEmpty() || lists.isNotEmpty())) "AniList" else null
    return if (bars.isEmpty() && lists.isEmpty() && facts.isEmpty()) null else ScoreBreakdown(bars, lists, facts, source)
}

private fun characterGroups(record: SeriesMetadata): List<CharacterGroup> {
    val seen = HashSet<String>()
    val people = record.characters.filter { seen.add(it.name.lowercase()) }
    val main = people.filter { it.role.equals("Main", true) }
    val supporting = people.filter { it.role.equals("Supporting", true) }
    val other = people.filter { it !in main && it !in supporting && !it.role.equals("Background", true) }
    return listOf(
        CharacterGroup("Main characters", main),
        CharacterGroup("Supporting characters", supporting + other),
    ).filter { it.people.isNotEmpty() }
}

private fun compact(count: Int): String =
    when {
        count >= MILLION -> "${(count / (MILLION / 10)) / 10.0}M".replace(".0M", "M")
        count >= THOUSAND -> "${(count / (THOUSAND / 10)) / 10.0}k".replace(".0k", "k")
        else -> count.toString()
    }

private fun detailRows(record: SeriesMetadata): List<DetailRow> =
    buildList {
        record.type?.let { add(DetailRow("Type", it)) }
        record.originalLanguage?.let { add(DetailRow("Language", it)) }
        record.status?.let { add(DetailRow("Status", it)) }
        published(record)?.let(::add)
        record.totalChapters?.let { add(DetailRow("Chapters", it.toString())) }
        record.totalVolumes?.let { add(DetailRow("Volumes", it.toString())) }
        val story = (record.authors + record.staff.filter { it.role.equals("Story", true) }.map { it.name }).distinct()
        val art = (record.artists + record.staff.filter { it.role.equals("Art", true) }.map { it.name }).distinct()
        if (story.isNotEmpty()) add(DetailRow("Story", story.joinToString(", ")))
        if (art.isNotEmpty()) add(DetailRow("Art", art.joinToString(", ")))
        record.licensedInEnglish?.let { add(DetailRow("English", if (it) "Licensed" else "Not licensed")) }
        record.contentRating?.takeIf { it.isNotBlank() }?.let { add(DetailRow("Content rating", it.replaceFirstChar(Char::uppercase))) }
        if (record.publishers.isNotEmpty()) add(DetailRow("Publishers", record.publishers.joinToString(", ")))
    }

private fun published(record: SeriesMetadata): DetailRow? {
    val start = record.startDate?.let(::monthYear)
    val end = record.endDate?.let(::monthYear)
    return when {
        start != null && end != null && start != end -> DetailRow("Published", "$start to $end")
        start != null && end != null -> DetailRow("Published", start)
        start != null -> DetailRow("Started", start)
        end != null -> DetailRow("Ended", end)
        else -> null
    }
}

// `2024-01-05` is `Jan 2024`; a bare year stays a year.
private fun monthYear(iso: String): String? {
    val parts = iso.substringBefore('T').split('-')
    val year = parts.firstOrNull()?.takeIf { it.length == YEAR_DIGITS && it.all(Char::isDigit) } ?: return null
    val month = parts.getOrNull(1)?.toIntOrNull()?.let { MONTHS.getOrNull(it - 1) }
    return if (month == null) year else "$month $year"
}

private fun altTitles(record: SeriesMetadata): List<String> {
    val shown = record.title.lowercase()
    return (listOfNotNull(record.nativeTitle) + record.alternateTitles)
        .map(String::trim)
        .filter { it.isNotEmpty() && it.lowercase() != shown }
        .distinctBy(String::lowercase)
}

private fun tagChips(
    record: SeriesMetadata,
    showSpoilers: Boolean,
): List<TagChip> =
    record.tags
        .filter { showSpoilers || !it.spoiler }
        .sortedByDescending { it.isGenre }
        .map { TagChip(it.name, it.spoiler, it.isGenre) }

private fun joinNames(names: List<String>): String =
    when (names.size) {
        0 -> ""
        1 -> names[0]
        2 -> "${names[0]} and ${names[1]}"
        else -> names.dropLast(1).joinToString(", ") + " and " + names.last()
    }
