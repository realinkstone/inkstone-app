package moe.boundless.feature.search.fanout

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.search.SearchMatchScope
import moe.boundless.core.model.search.SearchMatching
import moe.boundless.feature.search.SearchFailure
import moe.boundless.feature.search.SearchResultCard
import moe.boundless.feature.search.SearchSection
import moe.boundless.feature.search.SourceSearchStatus

/**
 * What the sources answered to the search on screen: the titles each kept after matching, the failures, and the cards the content
 * rules show. One answer replaces its source's block and touches no other, so a source landing costs its own titles and not the
 * ones already shown. Confined to the holder's lane.
 */
internal class SearchResults {
    /** The text the run was started for, or empty while no search is on screen. */
    var query: String = ""
        private set

    /** Whether a search is on screen: it was started and has not been cleared. */
    var started: Boolean = false
        private set

    private var asked: List<InstalledSource> = emptyList()
    private val answers = HashMap<String, List<SearchTitle>>()

    /** Titles a source gave for another name of the work: kept apart from [answers], so the answer to the typed name replaces its own. */
    private val extra = HashMap<String, List<SearchTitle>>()

    /** The other names the search also asked, for the line under the field. */
    var alsoSearched: List<String> = emptyList()
        private set
    private val failed = HashMap<String, String>()
    private val built = HashMap<String, SearchSection>()
    private val revealed = HashSet<String>()
    private var gate: SearchGate? = null

    /** Whether some source answered with at least one title that matches, before the content rules. */
    val foundSomething: Boolean get() = answers.values.any { it.isNotEmpty() } || extra.values.any { it.isNotEmpty() }

    /** Starts a search for [text] over [sources], forgetting the last one. What the reader revealed stays revealed. */
    fun begin(
        text: String,
        sources: List<InstalledSource>,
    ) {
        query = text
        started = true
        asked = sources
        answers.clear()
        extra.clear()
        alsoSearched = emptyList()
        failed.clear()
        built.clear()
    }

    /** Forgets the search on screen. */
    fun clear() {
        query = ""
        started = false
        asked = emptyList()
        answers.clear()
        extra.clear()
        alsoSearched = emptyList()
        failed.clear()
        built.clear()
    }

    /** Notes the other names the search also asks. */
    fun alsoAsking(names: List<String>) {
        alsoSearched = names
    }

    /**
     * Adds what [source] gave for another name of the work, [name]: its [results] cut down to what matches [name] in [scope]. A
     * title the source already gave under the typed name is not listed twice, and a failure is not told (the typed name's answer
     * is the one that counts).
     */
    fun alsoAnswered(
        source: InstalledSource,
        results: List<SourceManga>,
        name: String,
        scope: SearchMatchScope,
    ) {
        val seen = HashSet<String>()
        extra[source.id].orEmpty().forEach { seen.add(it.id) }
        val added = SearchMatching.matches(results, name, scope).filter { seen.add(it.mangaId) }
        if (added.isEmpty()) return
        extra[source.id] = extra[source.id].orEmpty() + added.map { it.toSearchTitle() }
        built.remove(source.id)
    }

    /** Takes the answer of [source]: its [results] cut down to what matches [text] in [scope]. Each id is listed once, the first wins. */
    fun answered(
        source: InstalledSource,
        results: List<SourceManga>,
        text: String,
        scope: SearchMatchScope,
    ) {
        val seen = HashSet<String>()
        val kept = SearchMatching.matches(results, text, scope).filter { seen.add(it.mangaId) }
        answers[source.id] = kept.map { it.toSearchTitle() }
        built.remove(source.id)
    }

    /** Takes the failure of [source]. */
    fun failed(
        source: InstalledSource,
        message: String,
    ) {
        failed[source.id] = message
    }

    /** Moves to [next] rules. The cards are drawn again only when some title would get another action. */
    fun regate(next: SearchGate) {
        if (!next.decidesLike(gate)) built.clear()
        gate = next
    }

    /** Shows the cover of a blurred title for as long as the screen lives. Returns whether it changed anything. */
    fun reveal(
        sourceId: String,
        mangaId: String,
    ): Boolean {
        val card = cardOf(sourceId, mangaId) ?: return false
        if (!card.coverBlurred || !revealed.add(revealKey(sourceId, mangaId))) return false
        built.remove(sourceId)
        return true
    }

    /** The card a reader sees for a title, or null when it is not on screen. */
    fun cardOf(
        sourceId: String,
        mangaId: String,
    ): SearchResultCard? = sectionOf(sourceId)?.results?.firstOrNull { it.mangaId == mangaId }

    /** Names of the sources among [live] that have not answered, in the order they were asked. */
    fun pendingNames(live: Set<String>): List<String> =
        asked.filter { it.id in live && it.id !in answers && it.id !in failed }.map { it.name }

    /** The sources among [live] that failed, in the order they were asked. */
    fun failures(live: Set<String>): List<SearchFailure> =
        asked.mapNotNull { source ->
            val message = failed[source.id]
            if (message == null || source.id !in live) null else SearchFailure(source.id, source.name, message)
        }

    /**
     * The blocks to draw, in the order the sources were asked: those with a card to show, and, with [hideEmpty] off, the
     * answered ones with none, as "No results" lines. Those lines come only with some source that has results, because a search
     * that found nothing anywhere is one empty state and not a list of empty lines.
     */
    fun sections(
        live: Set<String>,
        hideEmpty: Boolean,
    ): List<SearchSection> {
        val shown = ArrayList<SearchSection>()
        var anyResults = false
        for (source in asked) {
            if (source.id !in live) continue
            val section = sectionOf(source.id) ?: continue
            if (section.results.isNotEmpty()) anyResults = true
            shown += section
        }
        if (anyResults && !hideEmpty) return shown
        return shown.filter { it.results.isNotEmpty() }
    }

    /** The block of one source that answered, built once and kept until its answer or the rules change. */
    private fun sectionOf(sourceId: String): SearchSection? {
        built[sourceId]?.let { return it }
        val own = answers[sourceId] ?: return null
        val also = extra[sourceId].orEmpty()
        val titles = if (also.isEmpty()) own else own + also.filter { extraTitle -> own.none { it.id == extraTitle.id } }
        val rules = gate ?: return null
        val source = asked.firstOrNull { it.id == sourceId } ?: return null
        val cards = ArrayList<SearchResultCard>(titles.size)
        for (title in titles) {
            when (rules.actionOf(sourceId, title.rating, title.tags)) {
                ContentAction.Hide -> Unit
                ContentAction.Show -> cards += title.toCard(sourceId, blurred = false)
                ContentAction.Blur -> cards += title.toCard(sourceId, blurred = revealKey(sourceId, title.id) !in revealed)
            }
        }
        val section =
            SearchSection(
                sourceId = sourceId,
                sourceName = source.name,
                iconUrl = source.iconUrl,
                status = SourceSearchStatus.Done,
                results = cards,
            )
        built[sourceId] = section
        return section
    }
}
