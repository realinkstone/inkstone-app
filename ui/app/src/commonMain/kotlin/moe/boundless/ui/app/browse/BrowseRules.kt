package moe.boundless.ui.app.browse

import moe.boundless.core.common.ScreenError
import moe.boundless.core.model.MangaStatus
import moe.boundless.feature.browse.BrowseAvailability
import moe.boundless.feature.browse.BrowseHomeUiState
import moe.boundless.feature.browse.BrowsePill
import moe.boundless.feature.browse.EmptyReason
import moe.boundless.feature.browse.FeedSection
import moe.boundless.feature.browse.RailModule
import moe.boundless.feature.browse.SectionPhase
import moe.boundless.feature.browse.SourceBrowseEvent
import moe.boundless.feature.browse.SourceBrowseUiState
import moe.boundless.feature.browse.TagFilterState
import moe.boundless.feature.browse.TagStatus
import moe.boundless.feature.browse.TitleCard
import kotlin.math.floor

/** What the Browse tab shows under its tabs for its state. */
internal sealed interface BrowseHomeBody {
    /** The installed list is read once first; until then the tabs would lose a few a moment later. */
    data object Loading : BrowseHomeBody

    /** The Boundless page: where Browse opens on a fresh install, and what the tab of the same name shows. */
    data object Info : BrowseHomeBody

    /** The merged catalogue of every source (All Sources). */
    data object All : BrowseHomeBody

    /** The catalog of the source with [sourceId]. */
    data class Source(
        val sourceId: String,
    ) : BrowseHomeBody
}

/** The body for [state]. A selected source that is not in the list, or All Sources once it is not offered, shows the Boundless page. */
internal fun browseHomeBody(state: BrowseHomeUiState): BrowseHomeBody {
    val selected = state.selected
    return when {
        !state.isLoaded -> BrowseHomeBody.Loading
        selected == BrowsePill.All && state.allSourcesOffered -> BrowseHomeBody.All
        selected is BrowsePill.Source && state.sources.any { it.id == selected.sourceId } -> BrowseHomeBody.Source(selected.sourceId)
        else -> BrowseHomeBody.Info
    }
}

/** The id of the source whose page shows under the tabs, or null when the Boundless page, All Sources or the wait shows instead. */
public fun BrowseHomeUiState.shownSourceId(): String? = (browseHomeBody(this) as? BrowseHomeBody.Source)?.sourceId

/** Whether the merged page of All Sources shows under the tabs. */
public fun BrowseHomeUiState.showsAllSources(): Boolean = browseHomeBody(this) == BrowseHomeBody.All

/**
 * The tab [step] places from the chosen one, for the keys that page through the tabs of a desktop, or null when the chosen tab stays:
 * it is the first or the last one already.
 */
public fun BrowseHomeUiState.tabAfter(step: Int): BrowsePill? {
    val next = BrowseTabs.step(BrowseTabs.of(this), selected, step)
    return if (next == selected) null else next
}

/** The tabs of the Browse tab in order: the Boundless page, All Sources when it is offered, then one per enabled source. */
internal object BrowseTabs {
    fun of(state: BrowseHomeUiState): List<BrowsePill> =
        listOf(BrowsePill.Info) +
            (if (state.allSourcesOffered) listOf(BrowsePill.All) else emptyList()) +
            state.sources.map { BrowsePill.Source(it.id) }

    /**
     * The tab [step] places from [current] in [tabs]: Ctrl+PageDown and Ctrl+PageUp page through them as a swipe does on a phone. It
     * stops at the first and the last tab and never wraps round. A tab that is not in the list, such as a source that went away, counts
     * as the Boundless page, the first.
     */
    fun step(
        tabs: List<BrowsePill>,
        current: BrowsePill,
        step: Int,
    ): BrowsePill = tabs[(tabs.indexOf(current).coerceAtLeast(0) + step).coerceIn(0, tabs.lastIndex)]

    /** The key a page keeps its scroll under: it follows the page when the list of tabs changes. */
    fun key(pill: BrowsePill): String =
        when (pill) {
            BrowsePill.Info -> "boundless"
            BrowsePill.All -> "all"
            is BrowsePill.Source -> "source:${pill.sourceId}"
        }
}

/** What sits under the tabs of a source's page. */
internal sealed interface SourceBrowseBody {
    /** The installed list or the first page is on its way. */
    data object Loading : SourceBrowseBody

    /** The source cannot be browsed: a full screen explanation and no request. */
    data class Unavailable(
        val availability: BrowseAvailability,
    ) : SourceBrowseBody

    /** The first page failed and nothing is shown: the error with Retry. */
    data class Failed(
        val error: ScreenError,
    ) : SourceBrowseBody

    /** Nothing to show, and why. */
    data class Empty(
        val reason: EmptyReason,
    ) : SourceBrowseBody

    /** The cover grid with the footer under it. */
    data class Grid(
        val footer: GridFooter,
    ) : SourceBrowseBody
}

/** What the last full width item of the grid says. The end of a feed has no footer. */
internal sealed interface GridFooter {
    data object None : GridFooter

    /** A page is in flight. */
    data object Loading : GridFooter

    /** The last page failed: its message with Retry, above the titles that were kept. */
    data class Failed(
        val error: ScreenError,
    ) : GridFooter
}

/** What a source's page shows for this state. */
internal fun sourceBrowseBody(state: SourceBrowseUiState): SourceBrowseBody {
    val error = state.error
    val reason = state.emptyReason
    return when {
        state.availability == BrowseAvailability.Loading -> SourceBrowseBody.Loading

        state.availability != BrowseAvailability.Ready -> SourceBrowseBody.Unavailable(state.availability)

        state.items.isNotEmpty() -> SourceBrowseBody.Grid(gridFooter(state, error))

        error != null -> SourceBrowseBody.Failed(error)

        reason != null && !state.paging.isLoading -> SourceBrowseBody.Empty(reason)

        // The first page is in flight, or about to be: the holder asks as soon as the source is ready.
        else -> SourceBrowseBody.Loading
    }
}

private fun gridFooter(
    state: SourceBrowseUiState,
    error: ScreenError?,
): GridFooter =
    when {
        error != null -> GridFooter.Failed(error)
        state.paging.isLoading -> GridFooter.Loading
        else -> GridFooter.None
    }

/** What the genre sheet shows for the state of the filter. */
internal sealed interface TagSheetBody {
    /** The tags are on their way. The sheet asks as it opens, so "not loaded" is only the moment before. */
    data object Loading : TagSheetBody

    /** The source's tags as rows. [firstOnlyNote] is set while more than one is chosen: some sources read only the first. */
    data class Choices(
        val firstOnlyNote: Boolean,
    ) : TagSheetBody

    /** The source declares no filter. */
    data object NoFilters : TagSheetBody

    /** Asking failed. Retry asks again. */
    data object Failed : TagSheetBody
}

/** The sheet body for [tags]. */
internal fun tagSheetBody(tags: TagFilterState): TagSheetBody =
    when (tags.status) {
        TagStatus.NotLoaded, TagStatus.Loading -> TagSheetBody.Loading
        TagStatus.Ready -> TagSheetBody.Choices(firstOnlyNote = tags.selectedIds.size > 1)
        TagStatus.Unavailable -> TagSheetBody.NoFilters
        TagStatus.Failed -> TagSheetBody.Failed
    }

/**
 * The event for text the reader typed in the search field, or null when it would change nothing. The holder trims the text it is
 * given, so the comparison is on the trimmed text too, and a field with only spaces in it clears the search.
 */
internal fun searchEventFor(
    typed: String,
    current: String,
): SourceBrowseEvent.Search? {
    val text = typed.trim()
    return if (text == current) null else SourceBrowseEvent.Search(text)
}

/** The episode count a card writes under its title, or null for none, zero or one: a single episode is a film, its year says more. */
internal fun TitleCard.shownCount(): Int? = chapterCount?.takeIf { it > 1 }

/**
 * The mono line under a hero title: the year, then the title's first tags once its details are in, else the genre its card carries.
 */
internal fun heroFacts(
    card: TitleCard,
    facts: TitleFacts?,
): String {
    val tags = facts?.shownTags?.takeIf { it.isNotEmpty() } ?: listOfNotNull(card.genre?.takeIf { it.isNotBlank() })
    return (listOfNotNull(card.year?.takeIf { it.isNotBlank() }) + tags).joinToString(" · ")
}

/** The status a cover wears. Completed says nothing of a single episode, a film, so it is left off. */
internal fun coverStatus(
    status: MangaStatus,
    episodes: Int?,
): MangaStatus = if (status == MangaStatus.Completed && episodes == 1) MangaStatus.Unknown else status

/** What a tap on a cover does: a blurred one is shown first, a shown one is opened. */
internal fun TitleCard.tapEvent(): SourceBrowseEvent =
    if (coverBlurred) SourceBrowseEvent.RevealCover(mangaId) else SourceBrowseEvent.OpenTitle(mangaId)

/**
 * Whether the page opens with the hero: the lead feed is the Spotlight and has covers to show, or is still on its way (a place holds
 * its room, so the page does not jump when it arrives). A lead that failed or came back empty has no hero.
 */
internal fun List<FeedSection>.leadsWithHero(): Boolean {
    val lead = firstOrNull() ?: return false
    if (lead.module != RailModule.Spotlight) return false
    return when (val phase = lead.phase) {
        SectionPhase.Loading -> true
        is SectionPhase.Ready -> phase.items.isNotEmpty()
        SectionPhase.Empty, is SectionPhase.Failed -> false
    }
}

/**
 * Whether a feed is a ranking (popular, trending, top rated) and so earns rank numerals, against a feed in time order (latest updates,
 * new releases, recently added) where a number means nothing. The same words as the iPhone's `RankedFeeds`.
 */
internal object RankedFeeds {
    private val RANKING = listOf("popular", "trending", "top", "rated", "rating", "best", "most", "ranking", "rank", "hot", "favorite")

    /** Whether [feedName] says it is a ranking. The id is not read: a source's own ids would give a plain row numerals. */
    fun isRanking(feedName: String): Boolean {
        val name = feedName.lowercase()
        return RANKING.any { name.contains(it) }
    }
}

/** The numbers of the rails, the hero and the grid of a source's page. Pure, so a test pins them. */
internal object BrowseRecipes {
    /** The titles the hero shows, and how many follow it in the ranked row. */
    const val HERO_COUNT = 5
    const val RANKED_COUNT = 10

    /** The rank the ranked row starts at: the one after the hero's last. */
    const val FIRST_RANK = HERO_COUNT + 1

    /** The height of the hero on a phone and on a wide window. */
    const val HERO_HEIGHT_DP = 460
    const val HERO_WIDE_HEIGHT_DP = 400

    /** From this width on the hero keeps its art to the end side and its words to the start side. */
    const val WIDE_DP = 720
    const val WIDE_ART_FRACTION = 0.6f
    const val WIDE_TEXT_FRACTION = 0.4f

    /** A poster is two thirds as wide as it is tall. */
    const val POSTER_ASPECT = 1.5f

    /** The width past which posters stop growing: a wider window shows more of them. A desktop window has no such width. */
    const val CONTENT_MAX_DP = 1100f

    /** The headline is the largest the width allows up to this size. */
    const val HEADLINE_LARGEST_SP = 104

    /** How far the headline scrolls before the bar says the title in its place. */
    const val HEADLINE_GONE_DP = 64

    /** The space between two posters of a rail. */
    const val RAIL_GAP_DP = 12

    /** A poster of a rail is this wide: at least [POSTER_MIN_DP], at most [POSTER_MAX_DP]. */
    const val POSTER_MIN_DP = 124f
    const val POSTER_MAX_DP = 148f

    /** The share of the next poster a rail lets show at the edge, so the row reads as one that scrolls. */
    const val PEEK = 0.42f

    /** The first plate of a Plates rail is this many times as wide as the rest. */
    const val LEAD_PLATE_SCALE = 1.45f

    /** A landscape card (a still with the title's logo) is this wide, at 16 by 9. */
    const val LANDSCAPE_DP = 252f
    const val LANDSCAPE_TALL = 9f / 16f

    /** The ledger shows this many rows in a column, and a column is this wide at most. */
    const val LEDGER_ROWS = 3
    const val LEDGER_COLUMN_MAX_DP = 340f
    const val LEDGER_COVER_DP = 60

    /** The sheet is two rows of covers this wide. */
    const val SHEET_ROWS = 2
    const val SHEET_COVER_DP = 104

    /** The size of a rank numeral beside a poster [posterWidthDp] wide, and how much of the poster covers it. */
    const val RANK_HEIGHT_FRACTION = 0.5f
    const val RANK_OVERLAP_FRACTION = 0.12f

    /**
     * Whether a rail of [items] is drawn as landscape cards: when most of its titles come with a still and a logo, as a film catalog's
     * do. The iPhone decides it the same way.
     */
    fun isLandscape(items: List<TitleCard>): Boolean =
        items.isNotEmpty() && items.count { it.logo != null && it.backdrop != null } * 2 > items.size

    /**
     * The poster width for a rail [windowWidthDp] wide. The width is chosen inside the allowed range so a whole number of posters and a
     * [PEEK] of the next one fill the row.
     */
    fun posterWidthDp(
        windowWidthDp: Float,
        capDp: Float = CONTENT_MAX_DP,
    ): Float {
        val room = (windowWidthDp.coerceAtMost(capDp) - GUTTER_DP).coerceAtLeast(0f)
        val whole = floor(room / (POSTER_MIN_DP + RAIL_GAP_DP)).coerceAtLeast(1f)
        val wanted = room / (whole + PEEK) - RAIL_GAP_DP
        return wanted.coerceIn(POSTER_MIN_DP, POSTER_MAX_DP)
    }

    /** The rank of the item at [index] in a row that starts at [first]. */
    fun rankOf(
        index: Int,
        first: Int = FIRST_RANK,
    ): Int = first + index

    /** The size of the numeral, in dp, beside a poster [posterWidthDp] wide. */
    fun numeralSizeDp(posterWidthDp: Float): Float = posterWidthDp * POSTER_ASPECT * RANK_HEIGHT_FRACTION

    /** The columns of a ledger in a rail [widthDp] wide: one column fills the width up to its maximum, a wide window shows several. */
    fun ledgerColumnDp(
        widthDp: Float,
        capDp: Float = CONTENT_MAX_DP,
    ): Float {
        val room = (widthDp.coerceAtMost(capDp) - GUTTER_DP).coerceAtLeast(0f)
        val whole = floor(room / (LEDGER_COLUMN_MAX_DP * 0.8f + RAIL_GAP_DP)).coerceAtLeast(1f)
        val wanted = room / (whole + PEEK) - RAIL_GAP_DP
        return wanted.coerceIn(240f, LEDGER_COLUMN_MAX_DP)
    }

    private const val GUTTER_DP = 18f
}

/** What the bar over a page says about how far the page has scrolled. */
internal object BarRules {
    /** Whether the bar says the title: once the headline of the page has scrolled off. */
    fun titleShown(
        index: Int,
        offset: Int,
        gonePx: Float,
    ): Boolean = index > 0 || offset > gonePx

    /** Whether the tabs have scrolled off the top, so a copy of them stays pinned under the bar. [tabsTopPx] is where they start. */
    fun tabsPinned(
        index: Int,
        offset: Int,
        tabsTopPx: Float,
    ): Boolean = index > 0 || offset >= tabsTopPx
}
