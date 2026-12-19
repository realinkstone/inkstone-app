package moe.boundless.feature.search.fanout

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.catalog.CatalogAliases
import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.data.sources.catalog.SearchNameLookup
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** The most other names one search asks the sources for, so a search costs at most this many more requests per source. */
internal const val MAX_ALTERNATE_NAMES: Int = 2

/** How long the title databases may take before the search goes on with the name typed alone. */
internal val NAMES_TIMEOUT: Duration = 6.seconds

/** The other names of the work a search names, from the title databases, so a source that lists it under another name is asked too. */
internal fun interface SearchNames {
    /** The other names of the work [query] names, best first: none when the databases do not know it or do not answer in time. */
    suspend fun alternatesOf(
        query: String,
        kind: SearchContentKind,
    ): List<String>
}

/**
 * The other names to search for, out of the [names] a database gives for the work [query] names: not the query itself, one of each
 * spelling, in the Latin alphabet when the query is (a source that lists English or romaji titles cannot match a native name), at
 * most [MAX_ALTERNATE_NAMES]. Pure, so a test pins it.
 */
internal fun pickAlternates(
    query: String,
    names: List<String>,
): List<String> {
    val asked = CatalogAliases.compactOf(query)
    val latin = isLatin(query)
    val seen = hashSetOf(asked)
    val picked = ArrayList<String>()
    for (name in names) {
        val text = name.trim()
        if (text.length < MIN_NAME_LENGTH || (latin && !isLatin(text))) continue
        if (!seen.add(CatalogAliases.compactOf(text))) continue
        picked += text
        if (picked.size == MAX_ALTERNATE_NAMES) break
    }
    return picked
}

private const val MIN_NAME_LENGTH = 2

/** Whether most of the letters of [text] are in the Latin alphabet (with accents). A text with no letters counts as Latin. */
private fun isLatin(text: String): Boolean {
    var letters = 0
    var latin = 0
    for (char in text) {
        if (!char.isLetter()) continue
        letters++
        if (char.code < LATIN_END) latin++
    }
    return letters == 0 || latin * 2 >= letters
}

private const val LATIN_END = 0x250

/**
 * [SearchNames] from the title databases ([SearchNameLookup]): the work a typed name is close to, asked as a comic for a Comics or All
 * search and as a novel for a Novels one (and as a novel after a comic found nothing, for All). An answer is kept for the
 * session, so a second search of the same name asks nothing. A failure or a slow answer is no names, and is not kept.
 */
internal class CatalogSearchNames(
    private val lookup: SearchNameLookup,
    private val timeout: Duration = NAMES_TIMEOUT,
) : SearchNames {
    private val lock = Mutex()
    private val kept = HashMap<String, List<String>>()

    override suspend fun alternatesOf(
        query: String,
        kind: SearchContentKind,
    ): List<String> {
        val key = kind.storedName + "|" + CatalogAliases.compactOf(query)
        lock.withLock { kept[key] }?.let { return it }
        val answered = withTimeoutOrNull(timeout) { ask(query, kind) } ?: return emptyList()
        val names = pickAlternates(query, answered)
        lock.withLock { kept[key] = names }
        return names
    }

    private suspend fun ask(
        query: String,
        kind: SearchContentKind,
    ): List<String>? {
        val novelFirst = kind == SearchContentKind.Novels
        val first = (lookup.namesFor(query, novelFirst) as? Outcome.Success)?.value
        if (first != null || kind != SearchContentKind.All) return first
        return (lookup.namesFor(query, true) as? Outcome.Success)?.value
    }
}
