package moe.boundless.data.metadata

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.core.common.Outcome
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** What the databases know about a series, found by its name. */
public interface MetadataRepository {
    /**
     * The record of the series that goes by one of [titles] (the source's title first, then any other names it gave), or null when no
     * database has one by that name. A match is an exact name after case and punctuation are ignored: a wrong series is worse than none.
     * [novel] asks for a novel rather than a comic. A failure is a network or server one and is not kept; an answer, even none, is kept
     * for an hour.
     */
    public suspend fun forSeries(
        titles: List<String>,
        novel: Boolean,
    ): Outcome<SeriesMetadata?>

    /**
     * Every name of the work a typed [query] is close to, from MangaBaka and AniList: the romaji, the English, the native title and
     * the synonyms. The query need not be a name exactly: "re zero ex" and "rezero kara hajimeru" find their work. Null when no work is
     * close enough. A failure is the network or a server, and only when both databases failed.
     */
    public suspend fun namesFor(
        query: String,
        novel: Boolean,
    ): Outcome<List<String>?> = Outcome.Success(null)
}

private const val MAX_SEARCHES = 3

/** Lower case with only letters and digits, so "Solo Leveling!" and "solo-leveling" are the same name. */
internal fun normalizeTitle(title: String): String = title.lowercase().filter { it.isLetterOrDigit() }

internal class DefaultMetadataRepository(
    private val api: MangaBakaApi,
    private val aniList: AniListApi,
    private val clock: Clock,
) : MetadataRepository {
    private val mutex = Mutex()
    private val kept = HashMap<String, Pair<Instant, SeriesMetadata?>>()

    override suspend fun forSeries(
        titles: List<String>,
        novel: Boolean,
    ): Outcome<SeriesMetadata?> {
        val asked =
            titles
                .map(String::trim)
                .filter(String::isNotEmpty)
                .distinctBy(::normalizeTitle)
                .take(MAX_SEARCHES)
        if (asked.isEmpty()) return Outcome.Success(null)
        val key = (if (novel) "n:" else "c:") + normalizeTitle(asked.first())
        mutex.withLock {
            val hit = kept[key]
            if (hit != null && clock.now() - hit.first < 1.hours) return Outcome.Success(hit.second)
        }
        val found =
            when (val result = find(asked, novel)) {
                is Outcome.Failure -> return result
                is Outcome.Success -> result.value
            }
        mutex.withLock { kept[key] = clock.now() to found }
        return Outcome.Success(found)
    }

    override suspend fun namesFor(
        query: String,
        novel: Boolean,
    ): Outcome<List<String>?> {
        val asked = query.trim()
        if (FuzzyTitles.compact(asked).length < FuzzyTitles.MIN_LENGTH) return Outcome.Success(null)
        val fromAniList = aniList.search(asked, novel)
        val fromBaka = api.search(asked, novel)
        val names = LinkedHashSet<String>()
        for (result in listOf(fromAniList, fromBaka)) {
            val found = (result as? Outcome.Success)?.value?.firstOrNull { FuzzyTitles.matches(asked, it.titles) } ?: continue
            names += found.titles.map(String::trim).filter(String::isNotEmpty)
        }
        return when {
            names.isNotEmpty() -> Outcome.Success(names.toList())
            fromAniList is Outcome.Failure && fromBaka is Outcome.Failure -> fromAniList
            else -> Outcome.Success(null)
        }
    }

    // MangaBaka first, then AniList over it. A database that fails or does not know the title is left out; only when both fail does
    // the reader hear of it.
    private suspend fun find(
        asked: List<String>,
        novel: Boolean,
    ): Outcome<SeriesMetadata?> {
        val names = asked.mapTo(HashSet(), ::normalizeTitle)
        val base = findMangaBaka(asked, names, novel)
        val extra = findAniList(asked, names, novel)
        val baseRecord = (base as? Outcome.Success)?.value
        val extraRecord = (extra as? Outcome.Success)?.value
        return when {
            baseRecord != null && extraRecord != null -> Outcome.Success(baseRecord.mergedWith(extraRecord))
            baseRecord != null -> Outcome.Success(baseRecord)
            extraRecord != null -> Outcome.Success(extraRecord.asRecord())
            base is Outcome.Failure -> base
            extra is Outcome.Failure -> extra
            else -> Outcome.Success(null)
        }
    }

    private suspend fun findMangaBaka(
        asked: List<String>,
        names: Set<String>,
        novel: Boolean,
    ): Outcome<SeriesMetadata?> {
        for (title in asked) {
            val candidates =
                when (val result = api.search(title, novel)) {
                    is Outcome.Failure -> return result
                    is Outcome.Success -> result.value
                }
            val match = candidates.firstOrNull { candidate -> candidate.titles.any { normalizeTitle(it) in names } } ?: continue
            return when (val record = api.series(match.id)) {
                is Outcome.Failure -> {
                    record
                }

                is Outcome.Success -> {
                    Outcome.Success(
                        record.value?.copy(relations = api.relations(match.id), alsoLike = api.alsoLike(match.id)),
                    )
                }
            }
        }
        return Outcome.Success(null)
    }

    private suspend fun findAniList(
        asked: List<String>,
        names: Set<String>,
        novel: Boolean,
    ): Outcome<AniListRecord?> {
        for (title in asked) {
            val candidates =
                when (val result = aniList.search(title, novel)) {
                    is Outcome.Failure -> return result
                    is Outcome.Success -> result.value
                }
            val match = candidates.firstOrNull { candidate -> candidate.titles.any { normalizeTitle(it) in names } } ?: continue
            return aniList.media(match.id)
        }
        return Outcome.Success(null)
    }
}
