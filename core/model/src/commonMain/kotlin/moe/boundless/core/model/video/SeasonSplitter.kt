package moe.boundless.core.model.video

import moe.boundless.core.model.SourceChapter
import kotlin.math.floor
import kotlin.math.max

/** What a [WatchGroup] is. */
public enum class WatchGroupKind {
    Season,
    Specials,
    Movies,
    Ova,
}

/** One group the detector found: a season, or the specials, the OVAs or the movies. */
public data class WatchGroup(
    /** `s1`, `s2`, ..., `specials`, `ova`, `movies`. */
    val id: String,
    /** "Season 2", "Specials", "OVAs", "Movies", or the source's own name for the season. */
    val label: String,
    val kind: WatchGroupKind,
    /** The picture a source sent for the season (`seasonCover`), or null. */
    val cover: String? = null,
)

/**
 * The groups of a title and which one each chapter belongs to. [groups] are in watching order: the seasons ascending, then the
 * specials, the OVAs and the movies. A title with no season signal, or with only one group, is one flat list and [groups] is empty.
 */
public class WatchGroups internal constructor(
    public val groups: List<WatchGroup>,
    private val groupOfChapter: IntArray,
) {
    /** One list, no groups. */
    public val isFlat: Boolean get() = groups.isEmpty()

    /** The index in [groups] of the chapter at [chapterIndex] of the list that was detected, or -1 for a flat list. */
    public fun groupIndexOf(chapterIndex: Int): Int = if (isFlat) -1 else groupOfChapter[chapterIndex]

    /** The group of the chapter at [chapterIndex], or null for a flat list. */
    public fun groupOf(chapterIndex: Int): WatchGroup? = groups.getOrNull(groupIndexOf(chapterIndex))

    public companion object {
        public val Flat: WatchGroups = WatchGroups(emptyList(), IntArray(0))
    }
}

/**
 * Finds the seasons of a video title from its episode list. Pure. The signals, strongest first:
 *
 * 1. The source's own `season` and `seasonName` (season 0 is the specials). One chapter carrying them is enough.
 * 2. "S2E05", "Season 2", "2nd Season", "Second Season", "Staffel 2", "Saison 2" in the names or ids, when at least half of the
 *    episodes carry one. "Part 2" is never a season marker: a part continues the season.
 * 3. The episode number starting over (to 1, or to under half of the one before) when the list is read in watching order.
 *
 * Specials, OVAs and movies are told apart by number (0 or a fraction) and by name ("Special 1", "OVA 2", "Movie", "(Recap)") and
 * go in groups of their own after the seasons. A list read newest first is turned around before step 3. Limits: a list whose seasons
 * simply continue the numbering (26, 27, ...) has no signal and stays flat, and a source that lists sub and dub as two runs of
 * numbers gets a second season of dubs unless it sends seasons.
 */
public object SeasonSplitter {
    private const val SPECIALS = 0
    private const val OVA = 1
    private const val MOVIES = 2

    private val seasonPatterns =
        listOf(
            Regex("\\bS(\\d{1,2})\\s*[-_. ]?\\s*E(?:P)?\\s*\\d{1,4}\\b", RegexOption.IGNORE_CASE),
            Regex("\\bseason\\s*[-_.:]?\\s*(\\d{1,2})\\b", RegexOption.IGNORE_CASE),
            Regex("\\b(\\d{1,2})(?:st|nd|rd|th)\\s*[-_ ]?season\\b", RegexOption.IGNORE_CASE),
            Regex("\\bstaffel\\s*[-_.:]?\\s*(\\d{1,2})\\b", RegexOption.IGNORE_CASE),
            Regex("\\b(?:saison|temporada|stagione|sezon)\\s*[-_.:]?\\s*(\\d{1,2})\\b", RegexOption.IGNORE_CASE),
        )
    private val ordinalSeason =
        Regex("\\b(first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth)\\s*[-_ ]?season\\b", RegexOption.IGNORE_CASE)
    private val ordinals = listOf("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth")
    private val idSeparators = Regex("[-_/?=&#+]")

    /** Detects the groups of [chapters], given in the order the source listed them. */
    public fun detect(chapters: List<SourceChapter>): WatchGroups {
        if (chapters.size < 2) return WatchGroups.Flat
        val numbered = chapters.any { it.number > 0.0 }
        val fractional = chapters.count { it.number > 0.0 && it.number != floor(it.number) }
        // A source that numbers 1.1, 1.2, 2.1 has no special episodes among its fractions.
        val fractionsAreNormal = fractional * 2 >= max(1, chapters.count { it.number > 0.0 })
        val extras = IntArray(chapters.size) { extraOf(chapters[it], numbered, fractionsAreNormal) }
        val regular = chapters.indices.filter { extras[it] < 0 }

        val seasonNumbers = seasonNumbers(chapters, regular)
        val numbers = seasonNumbers.distinct().sorted()
        val groups = ArrayList<WatchGroup>()
        val groupOfChapter = IntArray(chapters.size)
        val indexOfNumber = HashMap<Int, Int>()
        for (n in numbers) {
            indexOfNumber[n] = groups.size
            val labelled = regular.indices.firstOrNull { seasonNumbers[it] == n && chapters[regular[it]].seasonLabel != null }
            val label = labelled?.let { chapters[regular[it]].seasonLabel } ?: "Season $n"
            val cover =
                regular.indices.firstNotNullOfOrNull { position ->
                    chapters[regular[position]].takeIf { seasonNumbers[position] == n }?.seasonCover
                }
            groups += WatchGroup("s$n", label, WatchGroupKind.Season, cover)
        }
        regular.forEachIndexed { position, index -> groupOfChapter[index] = indexOfNumber.getValue(seasonNumbers[position]) }
        for ((extra, group) in listOf(
            SPECIALS to WatchGroup("specials", "Specials", WatchGroupKind.Specials),
            OVA to WatchGroup("ova", "OVAs", WatchGroupKind.Ova),
            MOVIES to WatchGroup("movies", "Movies", WatchGroupKind.Movies),
        )) {
            val members = chapters.indices.filter { extras[it] == extra }
            if (members.isEmpty()) continue
            members.forEach { groupOfChapter[it] = groups.size }
            groups += group.copy(cover = members.firstNotNullOfOrNull { chapters[it].seasonCover })
        }
        // A single group is just the list.
        return if (groups.size < 2) WatchGroups.Flat else WatchGroups(groups, groupOfChapter)
    }

    // Which extra group a chapter belongs to, or -1 for a regular episode.
    private fun extraOf(
        chapter: SourceChapter,
        anyNumbered: Boolean,
        fractionsAreNormal: Boolean,
    ): Int {
        val season = chapter.season
        if (season == 0) return SPECIALS
        // The source's season number is the last word on a chapter in a season.
        if (season != null) return -1
        chapter.seasonLabel?.let { label -> extraOfKind(EpisodeNames.kindOf(label))?.let { return it } }
        extraOfKind(EpisodeNames.kindOf(chapter.name))?.let { return it }
        if (!anyNumbered) return -1
        if (chapter.number <= 0.0) return SPECIALS
        if (chapter.number != floor(chapter.number) && !fractionsAreNormal) return SPECIALS
        return -1
    }

    private fun extraOfKind(kind: EpisodeKind): Int? =
        when (kind) {
            EpisodeKind.Special -> SPECIALS
            EpisodeKind.Ova -> OVA
            EpisodeKind.Movie -> MOVIES
            EpisodeKind.Episode -> null
        }

    /** The season number of each regular chapter, in the order of [regular] (positions into [regular], not chapter indices). */
    private fun seasonNumbers(
        chapters: List<SourceChapter>,
        regular: List<Int>,
    ): List<Int> {
        if (regular.isEmpty()) return emptyList()
        val list = regular.map { chapters[it] }
        val sequence = watchingSequence(list)
        explicitNumbers(list, sequence)?.let { return it }
        patternNumbers(list, sequence)?.let { return it }
        return resetNumbers(list, sequence)
    }

    // The positions of [list] in watching order: the source's order, turned around when it counts down.
    private fun watchingSequence(list: List<SourceChapter>): List<Int> {
        var up = 0
        var down = 0
        for (i in 1 until list.size) {
            val before = list[i - 1].number
            val now = list[i].number
            if (before <= 0.0 || now <= 0.0) continue
            if (now > before) {
                up++
            } else if (now < before) {
                down++
            }
        }
        val positions = list.indices.toList()
        return if (down > up) positions.asReversed() else positions
    }

    // Step 1: the source's own numbers and names. Null when no chapter has either.
    private fun explicitNumbers(
        list: List<SourceChapter>,
        sequence: List<Int>,
    ): List<Int>? {
        if (list.none { it.season != null || it.seasonLabel != null }) return null
        val taken = list.mapNotNull { it.season }.filter { it > 0 }.toMutableSet()
        val byLabel = HashMap<String, Int>()
        val keyed = arrayOfNulls<Int>(list.size)
        for (position in sequence) {
            val chapter = list[position]
            val season = chapter.season?.takeIf { it > 0 }
            val label = chapter.seasonLabel?.lowercase()
            keyed[position] =
                when {
                    season != null -> season
                    label != null -> byLabel.getOrPut(label) { generateSequence(1) { it + 1 }.first { it !in taken }.also(taken::add) }
                    else -> null
                }
        }
        return carryForward(sequence, keyed)
    }

    // Step 2: "Season 2" and its kin in names or ids, when at least half of the episodes carry one.
    private fun patternNumbers(
        list: List<SourceChapter>,
        sequence: List<Int>,
    ): List<Int>? {
        val found = arrayOfNulls<Int>(list.size)
        for (i in list.indices) found[i] = patternSeason(list[i].name) ?: patternSeason(list[i].id.replace(idSeparators, " "))
        if (found.count { it != null } * 2 < list.size) return null
        return carryForward(sequence, found)
    }

    // Step 3: the number starting over begins a new season.
    private fun resetNumbers(
        list: List<SourceChapter>,
        sequence: List<Int>,
    ): List<Int> {
        val out = IntArray(list.size)
        var season = 1
        var previous = 0.0
        for (position in sequence) {
            val number = list[position].number
            if (number > 0.0) {
                if (previous > 0.0 && number < previous && (number <= 1.0 || number <= previous / 2)) season++
                previous = number
            }
            out[position] = season
        }
        return out.toList()
    }

    // A chapter with no number of its own takes the one before it in watching order. The first ones take the first number there is,
    // or season 1 when that is a later season: the episodes before "Season 2" are the first.
    private fun carryForward(
        sequence: List<Int>,
        keyed: Array<Int?>,
    ): List<Int> {
        val out = IntArray(keyed.size)
        val first = sequence.firstNotNullOfOrNull { keyed[it] } ?: 1
        var current = if (first > 1) 1 else first
        for (position in sequence) {
            keyed[position]?.let { current = it }
            out[position] = current
        }
        return out.toList()
    }

    private fun patternSeason(text: String): Int? {
        for (pattern in seasonPatterns) {
            pattern
                .find(text)
                ?.groupValues
                ?.get(1)
                ?.toIntOrNull()
                ?.takeIf { it > 0 }
                ?.let { return it }
        }
        val word =
            ordinalSeason
                .find(text)
                ?.groupValues
                ?.get(1)
                ?.lowercase() ?: return null
        return ordinals.indexOf(word) + 1
    }
}
