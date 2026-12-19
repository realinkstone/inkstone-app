package moe.boundless.feature.browse.paging

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.toScreenError
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.feature.browse.FeedChip
import moe.boundless.feature.browse.FeedSection
import moe.boundless.feature.browse.RailModule
import moe.boundless.feature.browse.SectionPhase
import moe.boundless.feature.browse.TitleCard

/** What one section is asked: the first page of one feed. */
internal typealias SectionFetch = suspend (BrowseRequest) -> Outcome<SourceSearchPage>

/**
 * The List layout of a source: the first page of every feed it declares, loaded at once but at most [MAX_PARALLEL] at a time, each
 * section with its own loading, empty and failed state so one feed that fails costs only its own row. Confined to [lane], as the pager
 * is: the caller only touches it from there, and so does every load it starts. [onChanged] runs on [lane] after each change.
 */
internal class FeedSections(
    private val scope: CoroutineScope,
    private val lane: CoroutineDispatcher,
    private val mapTitle: TitleCardMapper,
    private val onChanged: () -> Unit,
) {
    /** The sections in the order of the chips. Replaced, never changed in place. */
    var sections: List<FeedSection> = emptyList()
        private set

    private var gate = TitleGate(ContentRules(), null)
    private var medium: SourceMedium? = null
    private var fetch: SectionFetch? = null
    private var generation = 0
    private val jobs = HashMap<String, Job>()
    private val loaded = HashMap<String, List<LoadedTitle>>()
    private val revealed = HashSet<String>()
    private var permits = Semaphore(MAX_PARALLEL)

    /** Starts every section again for [chips] with [fetch]: drops what was loading and what was loaded, and asks. */
    fun reset(
        chips: List<FeedChip>,
        gate: TitleGate,
        medium: SourceMedium?,
        fetch: SectionFetch,
    ) {
        abandon()
        this.gate = gate
        this.medium = medium
        this.fetch = fetch
        generation += 1
        permits = Semaphore(MAX_PARALLEL)
        val modules = RailStyles.assign(chips)
        sections = chips.mapIndexed { index, chip -> FeedSection(chip, SectionPhase.Loading, modules[index]) }
        for (chip in chips) load(chip)
        onChanged()
    }

    /** Asks the section of [feedId] again after it failed. */
    fun retry(feedId: String) {
        val section = sections.firstOrNull { it.feed.id == feedId } ?: return
        if (section.phase !is SectionPhase.Failed) return
        replace(feedId, SectionPhase.Loading)
        load(section.feed)
        onChanged()
    }

    /** The content rules changed: the loaded titles are shown again under the new gate. */
    fun regate(next: TitleGate) {
        gate = next
        sections = sections.map { section -> loaded[section.feed.id]?.let { section.copy(phase = phaseOf(section, it)) } ?: section }
        onChanged()
    }

    /** The reader tapped a blurred cover to show it. */
    fun reveal(mangaId: String) {
        if (!revealed.add(mangaId)) return
        regate(gate)
    }

    /** Stops asking and empties the sections, for a source the screen may not load or a layout that does not show them. */
    fun stop() {
        abandon()
        fetch = null
        sections = emptyList()
        onChanged()
    }

    /** The card of [mangaId] in any section, for opening it. */
    fun card(mangaId: String): TitleCard? =
        sections.firstNotNullOfOrNull { section ->
            (section.phase as? SectionPhase.Ready)?.items?.firstOrNull { it.mangaId == mangaId }
        }

    private fun load(chip: FeedChip) {
        val fetch = fetch ?: return
        val started = generation
        jobs[chip.id] =
            scope.launch(lane) {
                val outcome = permits.withPermit { fetch(BrowseRequest(chip.id, null, emptyList(), medium)) }
                if (started != generation) return@launch
                when (outcome) {
                    is Outcome.Success -> {
                        val titles =
                            outcome.value.results
                                .distinctBy { it.mangaId }
                                .map { it.toLoadedTitle(withBlurb = true) }
                        loaded[chip.id] = titles
                        replace(chip.id, phaseOf(sections.first { it.feed.id == chip.id }, titles))
                    }

                    is Outcome.Failure -> {
                        replace(chip.id, SectionPhase.Failed(outcome.error.toScreenError()))
                    }
                }
                onChanged()
            }
    }

    private fun phaseOf(
        section: FeedSection,
        titles: List<LoadedTitle>,
    ): SectionPhase {
        val limit = limitOf(section.module)
        val cards = ArrayList<TitleCard>(minOf(titles.size, limit))
        for (title in titles) {
            if (cards.size == limit) break
            when (gate.actionFor(title.contentRating, title.tags)) {
                ContentAction.Hide -> Unit
                ContentAction.Blur -> cards += mapTitle(title, title.id !in revealed)
                ContentAction.Show -> cards += mapTitle(title, false)
            }
        }
        if (cards.isEmpty()) return SectionPhase.Empty
        val letters =
            if (section.module == RailModule.Sheet && RailStyles.isAlphaFeed(section.feed)) {
                LetterGroups.of(cards.map { it.title }, reverse = RailStyles.isReverseAlpha(section.feed))
            } else {
                null
            }
        return SectionPhase.Ready(cards, letters)
    }

    // The Spotlight needs its five and the ranked row ten more, a Sheet fills two rows past the edge of a wide screen.
    private fun limitOf(module: RailModule): Int =
        when (module) {
            RailModule.Spotlight -> SPOTLIGHT_ITEMS
            RailModule.Sheet -> SHEET_ITEMS
            else -> MAX_ITEMS
        }

    private fun replace(
        feedId: String,
        phase: SectionPhase,
    ) {
        sections = sections.map { if (it.feed.id == feedId) it.copy(phase = phase) else it }
    }

    private fun abandon() {
        generation += 1
        for (job in jobs.values) job.cancel()
        jobs.clear()
        loaded.clear()
    }

    private companion object {
        const val MAX_PARALLEL = 3
        const val MAX_ITEMS = 20
        const val SPOTLIGHT_ITEMS = 15
        const val SHEET_ITEMS = 48
    }
}
