package moe.boundless.ui.app.browse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.catalog.CatalogProgress
import moe.boundless.feature.browse.catalog.CatalogCard
import moe.boundless.feature.browse.catalog.CatalogOrder
import moe.boundless.feature.browse.catalog.MergedCatalogueEvent
import moe.boundless.feature.browse.catalog.MergedCatalogueUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.browse_pull_refresh
import moe.boundless.ui.app.resources.browse_release_refresh
import moe.boundless.ui.app.resources.catalogue_all_titles
import moe.boundless.ui.app.resources.catalogue_building
import moe.boundless.ui.app.resources.catalogue_empty_body
import moe.boundless.ui.app.resources.catalogue_empty_title
import moe.boundless.ui.app.resources.catalogue_latest
import moe.boundless.ui.app.resources.catalogue_popular
import moe.boundless.ui.app.resources.catalogue_progress_building
import moe.boundless.ui.app.resources.catalogue_progress_idle
import moe.boundless.ui.app.resources.catalogue_refresh
import moe.boundless.ui.app.resources.catalogue_row_count
import moe.boundless.ui.app.resources.catalogue_sources
import moe.boundless.ui.app.resources.catalogue_sources_of
import moe.boundless.ui.app.resources.catalogue_titles
import moe.boundless.ui.mint.AccentDot
import moe.boundless.ui.mint.LocalMintDesktop
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.PullToRefresh
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Keys and content types of the blocks of the page. A String key cannot equal the Int key of the header, so none can clash. */
private const val NOTE_KEY = "_note"
private const val STATE_KEY = "_state"
private const val REFRESH_KEY = "_refresh"
private const val NOTE_TYPE = "note"
private const val STATE_TYPE = "state"
private const val SECTION_TYPE = "section"
private const val REFRESH_TYPE = "refresh"

/** The keys of the three fixed rows, which also name them in the tags. */
private const val LATEST_KEY = "latest"
private const val POPULAR_KEY = "popular"
private const val ALL_KEY = "all"

/** The space between two rows, and the room under the last. */
private const val ROW_GAP_DP = 24
private const val BOTTOM_EXTRA_DP = 32

/** What the page shows in place of its rows, or that it shows them. */
internal enum class CatalogueBody { Loading, Empty, Rows }

/** The quiet line under the headline: how much is held, how many sources have been read, and that more is on its way. */
internal sealed interface CatalogueNote {
    data object Hidden : CatalogueNote

    data class Idle(
        val titles: Int,
        val sources: Int,
    ) : CatalogueNote

    data class Building(
        val titles: Int,
        val done: Int,
        val total: Int,
    ) : CatalogueNote
}

/** What the All Sources page says and shows. Pure, so a test pins it. */
internal object CatalogueRules {
    /** The page waits for the first read of the store and while the build has found nothing; empty means nothing is on its way. */
    fun bodyOf(state: MergedCatalogueUiState): CatalogueBody =
        when {
            !state.isLoaded -> CatalogueBody.Loading
            state.catalogueCount == 0 && state.isBuilding -> CatalogueBody.Loading
            state.isEmpty -> CatalogueBody.Empty
            else -> CatalogueBody.Rows
        }

    /** The line under the headline: nothing until the build has looked at the sources, then what it holds. */
    fun noteOf(progress: CatalogProgress): CatalogueNote =
        when {
            progress.sourcesTotal == 0 -> CatalogueNote.Hidden
            progress.building -> CatalogueNote.Building(progress.titles, progress.sourcesDone, progress.sourcesTotal)
            else -> CatalogueNote.Idle(progress.titles, progress.sourcesTotal)
        }

    /** A count with its thousands set apart, so 48210 reads as 48,210. */
    fun grouped(count: Int): String {
        val digits = count.toString()
        val sign = if (digits.startsWith("-")) "-" else ""
        val body = digits.removePrefix("-")
        return sign +
            body
                .reversed()
                .chunked(GROUP)
                .joinToString(",")
                .reversed()
    }

    private const val GROUP = 3
}

/**
 * The All Sources page of Browse: one scrolling list of rows of covers (Latest, Popular as a ranking, every title and a row for each
 * genre), each with See all, under the headline and the tabs of Browse. It paints from what the background build has stored and fills
 * in as it goes, and a quiet line says how much is held and how many sources have been read. Pulling down, or Refresh at the foot,
 * asks the sources again. Stateless: it shows [state] and sends [onEvent]; the host owns the state holder and puts the header of
 * [frame] first in the list through this page.
 */
@Composable
public fun AllSourcesPage(
    state: MergedCatalogueUiState,
    onEvent: (MergedCatalogueEvent) -> Unit,
    frame: BrowseFrame,
    modifier: Modifier = Modifier,
    pullToRefresh: Boolean = true,
) {
    val context = remember(onEvent) { CatalogueCellContext { card -> onEvent(CatalogueCardRules.tapEvent(card)) } }
    val onSeeAll: (CatalogOrder, String) -> Unit = remember(onEvent) { { order, tag -> onEvent(MergedCatalogueEvent.SeeAll(order, tag)) } }
    val onRefresh: () -> Unit = remember(onEvent) { { onEvent(MergedCatalogueEvent.Refresh) } }
    val body = CatalogueRules.bodyOf(state)
    PullToRefresh(
        refreshing = false,
        onRefresh = onRefresh,
        enabled = pullToRefresh && body == CatalogueBody.Rows,
        animate = frame.animate,
        pullWords = stringResource(Res.string.browse_pull_refresh),
        releaseWords = stringResource(Res.string.browse_release_refresh),
        modifier = modifier.fillMaxSize().testTag(CatalogueTags.PAGE),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val desktop = LocalMintDesktop.current
            val geometry =
                remember(maxWidth, desktop) {
                    RailGeometry(maxWidth.value, if (desktop) Float.MAX_VALUE else BrowseRecipes.CONTENT_MAX_DP)
                }
            LazyVerticalGrid(
                columns = GridCells.Fixed(1),
                modifier = Modifier.fillMaxSize(),
                state = frame.gridState,
                contentPadding = PaddingValues(bottom = frame.bottomInset + BOTTOM_EXTRA_DP.dp),
                verticalArrangement = Arrangement.spacedBy(ROW_GAP_DP.dp),
            ) {
                item(key = HEADER_KEY, contentType = HEADER_CONTENT_TYPE) { frame.header() }
                item(key = NOTE_KEY, contentType = NOTE_TYPE) { ProgressLine(state.progress, geometry, frame.animate) }
                when (body) {
                    CatalogueBody.Loading -> {
                        item(key = STATE_KEY, contentType = STATE_TYPE) { LoadingStrip(frame.animate) }
                    }

                    CatalogueBody.Empty -> {
                        item(key = STATE_KEY, contentType = STATE_TYPE) { CatalogueEmpty(onRefresh) }
                    }

                    CatalogueBody.Rows -> {
                        rows(state, geometry, context, onSeeAll)
                        item(key = REFRESH_KEY, contentType = REFRESH_TYPE) { RefreshAction(onRefresh, geometry) }
                    }
                }
            }
        }
    }
}

/** The rows in order: Latest, Popular as a ranking, every title with its count, then one row for each genre that has covers. */
private fun LazyGridScope.rows(
    state: MergedCatalogueUiState,
    geometry: RailGeometry,
    context: CatalogueCellContext,
    onSeeAll: (CatalogOrder, String) -> Unit,
) {
    row(LATEST_KEY, state.latest, ranked = false, geometry, context, { onSeeAll(CatalogOrder.Latest, "") }) {
        stringResource(Res.string.catalogue_latest)
    }
    row(POPULAR_KEY, state.popular, ranked = true, geometry, context, { onSeeAll(CatalogOrder.Popular, "") }) {
        stringResource(Res.string.catalogue_popular)
    }
    row(ALL_KEY, state.catalogue, ranked = false, geometry, context, { onSeeAll(CatalogOrder.Name, "") }) {
        stringResource(Res.string.catalogue_row_count, stringResource(Res.string.catalogue_all_titles), state.catalogueCount)
    }
    items(state.genres.filter { it.cards.isNotEmpty() }, key = { "genre:${it.tag}" }, contentType = { SECTION_TYPE }) { genre ->
        CatalogueSection(
            title = stringResource(Res.string.catalogue_row_count, genre.tag, genre.count),
            key = "genre_${genre.tag}",
            cards = genre.cards,
            ranked = false,
            geometry = geometry,
            context = context,
            onSeeAll = { onSeeAll(CatalogOrder.Popular, genre.tag) },
        )
    }
}

private fun LazyGridScope.row(
    key: String,
    cards: List<CatalogCard>,
    ranked: Boolean,
    geometry: RailGeometry,
    context: CatalogueCellContext,
    onSeeAll: () -> Unit,
    title: @Composable () -> String,
) {
    if (cards.isEmpty()) return
    item(key = key, contentType = SECTION_TYPE) {
        CatalogueSection(title(), key, cards, ranked, geometry, context, onSeeAll)
    }
}

/** A name with See all over a row of covers, as a source's feed is drawn; a ranking puts each place large behind its cover. */
@Composable
private fun CatalogueSection(
    title: String,
    key: String,
    cards: List<CatalogCard>,
    ranked: Boolean,
    geometry: RailGeometry,
    context: CatalogueCellContext,
    onSeeAll: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().testTag(CatalogueTags.section(key)), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        RailHeader(title, key, { onSeeAll() }, geometry)
        if (ranked) {
            NumeralRow(cards, { it.id }, geometry, firstRank = 1) { card, width -> CatalogueCell(card, context, width) }
        } else {
            PosterRow(cards, { it.id }, geometry) { card, width -> CatalogueCell(card, context, width) }
        }
    }
}

/** How much is held and how far the build has come, with a mark in the accent while pages are still being read. */
@Composable
private fun ProgressLine(
    progress: CatalogProgress,
    geometry: RailGeometry,
    animate: Boolean,
) {
    val note = CatalogueRules.noteOf(progress)
    val line =
        when (note) {
            CatalogueNote.Hidden -> {
                return
            }

            is CatalogueNote.Idle -> {
                stringResource(Res.string.catalogue_progress_idle, titlesWords(note.titles), sourcesWords(note.sources))
            }

            is CatalogueNote.Building -> {
                stringResource(
                    Res.string.catalogue_progress_building,
                    titlesWords(note.titles),
                    pluralStringResource(
                        Res.plurals.catalogue_sources_of,
                        note.total,
                        CatalogueRules.grouped(note.done),
                        CatalogueRules.grouped(note.total),
                    ),
                    stringResource(Res.string.catalogue_building),
                )
            }
        }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = geometry.side).testTag(CatalogueTags.PROGRESS),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (note is CatalogueNote.Building) AccentDot()
        MonoLabel(line, Modifier.weight(1f), maxLines = 2)
    }
}

@Composable
private fun titlesWords(count: Int): String = pluralStringResource(Res.plurals.catalogue_titles, count, CatalogueRules.grouped(count))

@Composable
private fun sourcesWords(count: Int): String = pluralStringResource(Res.plurals.catalogue_sources, count, CatalogueRules.grouped(count))

/** Refresh at the foot of the rows, for a window with no pull to give. */
@Composable
private fun RefreshAction(
    onRefresh: () -> Unit,
    geometry: RailGeometry,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = geometry.side)) {
        MintTextAction(
            stringResource(Res.string.catalogue_refresh),
            onRefresh,
            Modifier.testTag(CatalogueTags.REFRESH),
            tone = MintTone.Dim,
        )
    }
}

/** Nothing held and nothing on its way: the words, and the button that asks the sources again. */
@Composable
private fun CatalogueEmpty(onRefresh: () -> Unit) {
    StateColumn(
        headline = stringResource(Res.string.catalogue_empty_title),
        modifier = Modifier.testTag(CatalogueTags.EMPTY),
        note = stringResource(Res.string.catalogue_empty_body),
    ) {
        MintButton(stringResource(Res.string.catalogue_refresh), onRefresh, Modifier.testTag(CatalogueTags.EMPTY_ACTION))
    }
}
