package moe.boundless.core.model.video

import kotlin.experimental.ExperimentalObjCRefinement
import kotlin.math.abs
import kotlin.math.round
import kotlin.native.HiddenFromObjC

/** What a skippable stretch of an episode is. */
public enum class SkipMarkKind { Intro, Outro, Recap }

/** A skippable stretch, in seconds from the start of the episode. */
public data class SkipMark(
    val kind: SkipMarkKind,
    val start: Double,
    val end: Double,
)

/** A chapter a file or a stream carries: its title and where it runs, in seconds. */
public data class ChapterSpan(
    val title: String,
    val start: Double,
    val end: Double,
)

/** A series AniList knows, with the MyAnimeList number AniSkip is keyed by (null when it has none) and every name it goes by. */
public data class MalCandidate(
    val idMal: Int?,
    val titles: List<String>,
)

/**
 * Finds the opening, the ending and the recap of an episode its source marked none of. The layers, cheapest first: the chapters the
 * file or stream carries, then the times the community marked (AniSkip). What a source marked itself always wins. Pure, so the Apple
 * and Android players agree on every rule.
 */
public object SkipDetection {
    /**
     * The marks to add to an episode whose source marked the kinds in [existing]. A chapter fills a kind first, then [community] (asked
     * only while a kind is still missing) fills what is left; the first mark of each kind wins and none replaces a source's own.
     */
    @OptIn(ExperimentalObjCRefinement::class)
    @HiddenFromObjC
    public suspend fun detect(
        existing: Set<SkipMarkKind>,
        chapters: List<SkipMark>,
        community: suspend () -> List<SkipMark>,
    ): List<SkipMark> {
        val found = mutableListOf<SkipMark>()

        fun missing(kind: SkipMarkKind): Boolean = kind !in existing && found.none { it.kind == kind }
        for (mark in chapters) if (missing(mark.kind)) found += mark
        if (SkipMarkKind.entries.any(::missing)) {
            for (mark in community()) if (missing(mark.kind)) found += mark
        }
        return found
    }

    /** The chapters named like an opening, an ending or a recap, long enough to be one (more than five seconds). */
    public fun chapterMarks(chapters: List<ChapterSpan>): List<SkipMark> =
        chapters.mapNotNull { chapter ->
            val kind = classify(chapter.title) ?: return@mapNotNull null
            val valid = chapter.start.isFinite() && chapter.end.isFinite() && chapter.end > chapter.start + MIN_CHAPTER_SECONDS
            if (valid) SkipMark(kind, chapter.start, chapter.end) else null
        }

    /** What a chapter title stands for: an opening, an ending or a recap; null for the rest ("Part A", "Preview"). */
    public fun classify(title: String): SkipMarkKind? {
        val text = title.lowercase().trim()
        return when {
            text.isEmpty() -> null
            "recap" in text || "previously" in text -> SkipMarkKind.Recap
            "opening" in text || "intro" in text || "theme song" in text || isShortName(text, "op") -> SkipMarkKind.Intro
            "ending" in text || "outro" in text || "credits" in text || isShortName(text, "ed") -> SkipMarkKind.Outro
            else -> null
        }
    }

    // "op", "op 2", "op: Name", "op1": the short names fansub files give their chapters.
    private fun isShortName(
        text: String,
        short: String,
    ): Boolean =
        text == short || text.startsWith("$short ") || text.startsWith("$short:") || text.startsWith("${short}1") ||
            text.startsWith("${short}2")

    /** A name without case, spaces, marks or accents, so "Tomb Raider King!" and "tomb raider king" are the same. */
    public fun normalise(text: String): String =
        buildString {
            for (char in text.lowercase()) {
                val plain = FOLDED[char] ?: char
                if (plain.isLetterOrDigit()) append(plain)
            }
        }

    /**
     * The MyAnimeList number of the candidate whose name is the series' [name] (already [normalise]d); else the one whose name starts
     * with it, or that the name starts with when it is six characters or more (a season's own title). A guess is worse than none,
     * since the times of another series would be offered, so null when nothing is near.
     */
    public fun pick(
        candidates: List<MalCandidate>,
        name: String,
    ): Int? {
        val named = candidates.filter { it.idMal != null }
        named.firstOrNull { candidate -> candidate.titles.any { normalise(it) == name } }?.let { return it.idMal }
        val near =
            named.firstOrNull { candidate ->
                candidate.titles.any {
                    val other = normalise(it)
                    other.startsWith(name) || (name.startsWith(other) && other.length >= MIN_NEAR_NAME)
                }
            }
        return near?.idMal
    }

    private const val MIN_CHAPTER_SECONDS = 5.0
    private const val MIN_NEAR_NAME = 6

    // The letters with marks that romaji and European titles carry, to the plain letter a title is matched by.
    private val FOLDED: Map<Char, Char> =
        mapOf(
            'a' to "àáâãäåāăą",
            'c' to "çćč",
            'd' to "ďđ",
            'e' to "èéêëēĕėęě",
            'g' to "ĝğģ",
            'h' to "ĥ",
            'i' to "ìíîïĩīĭįı",
            'j' to "ĵ",
            'k' to "ķ",
            'l' to "ĺļľł",
            'n' to "ñńņň",
            'o' to "òóôõöøōŏő",
            'r' to "ŕř",
            's' to "śŝşš",
            't' to "ţť",
            'u' to "ùúûüũūŭůűų",
            'w' to "ŵ",
            'y' to "ýÿŷ",
            'z' to "źżž",
        ).flatMap { (plain, marked) -> marked.map { it to plain } }.toMap()
}

/**
 * What AniSkip answers for an episode, as rules. The times are the community's, marked against one cut of the episode, so a mark made
 * for a cut of another length would be off in this one and is left out.
 */
public object AniSkip {
    /** The kinds asked for: openings, endings (a "mixed" one carries a scene of the episode in it) and recaps. */
    public val TYPES: List<String> = listOf("op", "ed", "mixed-op", "mixed-ed", "recap")

    /** The mark one answer entry makes, or null when it is of another kind, backwards, or made for another cut than [duration]. */
    public fun mark(
        skipType: String,
        start: Double,
        end: Double,
        markedLength: Double?,
        duration: Double,
    ): SkipMark? {
        val otherCut = markedLength != null && markedLength > 0 && duration > 0 && abs(markedLength - duration) > MAX_LENGTH_GAP
        if (otherCut || !(end > start)) return null
        val kind =
            when (skipType) {
                "op", "mixed-op" -> SkipMarkKind.Intro
                "ed", "mixed-ed" -> SkipMarkKind.Outro
                "recap" -> SkipMarkKind.Recap
                else -> return null
            }
        return SkipMark(kind, start, end)
    }

    /** The address of the times of [episode] of the series MyAnimeList numbers [mal], for an episode of [duration] seconds. */
    public fun url(
        mal: Int,
        episode: Int,
        duration: Double,
    ): String {
        val length = if (duration.isFinite() && duration > 0) round(duration).toLong() else 0L
        val types = TYPES.joinToString("&") { "types=$it" }
        return "https://api.aniskip.com/v2/skip-times/$mal/$episode?$types&episodeLength=$length"
    }

    private const val MAX_LENGTH_GAP = 20.0
}
