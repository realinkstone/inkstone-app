package moe.boundless.kmp.series.page

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import moe.boundless.feature.series.ChapterListState
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.feature.series.SeriesUiState
import moe.boundless.feature.series.VolumesState
import moe.boundless.kmp.R
import moe.boundless.kmp.series.copies.AlsoAvailableSection
import moe.boundless.kmp.series.copies.LocalSeriesCopies
import moe.boundless.kmp.series.copies.SeriesCopiesUi
import moe.boundless.kmp.series.copies.mergedChapterArea
import moe.boundless.kmp.ui.components.AppSpinner
import moe.boundless.kmp.ui.components.EmptyState
import moe.boundless.kmp.ui.components.ErrorState
import moe.boundless.kmp.ui.components.StateAction
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.panel

/**
 * What the chapter rows need from the page besides the row: one "now" for the dates, the date writer, the words of the row menu
 * and the hoisted actions. [compactRows] trims the row padding, as the roomy two pane list does.
 */
@Immutable
internal class ChapterAreaContext(
    val nowMillis: Long,
    val dateFormats: ChapterDateFormats,
    val menuLabels: ChapterMenuLabels,
    val actions: SeriesActions,
    val compactRows: Boolean = false,
    val canDownload: Boolean = false,
    /** The chapters are drawn as a grid of cells, [gridColumns] across. */
    val grid: Boolean = false,
    val gridColumns: Int = 3,
    /** The copies of the title: their rows replace the chapter list while the reader chose All Sources. */
    val merged: SeriesCopiesUi? = null,
)

/**
 * The details items of the page: the header block and, when the Continue slot holds something, the Continue button. They are
 * items of the single column and the whole content of the details pane, so both layouts share them. The keys are Ints and cannot
 * clash with a chapter id.
 */
internal fun LazyListScope.infoItems(
    header: SeriesHeader,
    facts: HeroFacts,
    synopsisExpanded: Boolean,
    tapToExpandInfo: Boolean,
    slot: ResumeSlot,
    actions: SeriesActions,
) {
    item(key = KEY_HEADER, contentType = TYPE_HEADER) {
        SeriesHeaderBlock(
            header = header,
            facts = facts,
            synopsisExpanded = synopsisExpanded,
            onToggleSynopsis = actions.toggleSynopsis,
            onRevealCover = actions.revealCover,
        )
    }
    if (slot != ResumeSlot.None) {
        item(key = KEY_RESUME, contentType = TYPE_RESUME) {
            ResumeButton(slot = slot, onResume = actions.resume)
        }
    }
    // The other sources holding the title: draws nothing, and takes no height, for a local file or before the catalogue is read.
    item(key = KEY_COPIES, contentType = TYPE_COPIES) {
        LocalSeriesCopies.current?.let { AlsoAvailableSection(ui = it) }
    }
    // The reader's trackers for the title, drawn by the route that knows which title this is.
    item(key = KEY_TRACKING, contentType = TYPE_TRACKING) {
        LocalTrackingSlot.current()
    }
    // The friends reading the title: the strip draws nothing, and takes no height, when none shares it.
    item(key = KEY_FRIENDS, contentType = TYPE_FRIENDS) {
        Box(Modifier.padding(horizontal = Dimens.screenGutter)) { LocalFriendsSlot.current() }
    }
    // What the databases know about the title: its own lookup, so a slow database never holds up the page.
    item(key = KEY_ABOUT, contentType = TYPE_ABOUT) {
        MetadataCard(header = header, tapToExpand = tapToExpandInfo, modifier = Modifier.padding(horizontal = Dimens.screenGutter))
    }
}

/**
 * The chapter area: the rows keyed by chapter id, or one item saying why there are none (loading, failed, nothing listed, or
 * nothing matching the filters). It is the end of the single column and the whole list of the chapters pane.
 */
internal fun LazyListScope.chapterArea(
    chapters: ChapterListState,
    context: ChapterAreaContext,
) {
    val body = chapterAreaBody(chapters)
    if (body == ChapterAreaBody.Rows) {
        // A novel keeps the source's order, which is what lets "mark read up to here" work without chapter numbers.
        val sourceOrdered = !chapters.canSort
        if (context.grid) {
            items(
                chapters.rows.chunked(context.gridColumns),
                key = { "grid:${it.first().id}" },
                contentType = { "chapter_grid_row" },
            ) { cells ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.screenGutter, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    for (row in cells) {
                        ChapterGridCell(
                            row = row,
                            nowMillis = context.nowMillis,
                            dateFormats = context.dateFormats,
                            sourceOrdered = sourceOrdered,
                            menuLabels = context.menuLabels,
                            actions = context.actions,
                            canDownload = context.canDownload,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(context.gridColumns - cells.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            return
        }
        items(chapters.rows, key = { it.id }, contentType = { CHAPTER_CONTENT_TYPE }) { row ->
            ChapterRowItem(
                row = row,
                nowMillis = context.nowMillis,
                dateFormats = context.dateFormats,
                sourceOrdered = sourceOrdered,
                menuLabels = context.menuLabels,
                actions = context.actions,
                compact = context.compactRows,
                canDownload = context.canDownload,
            )
        }
    } else {
        item(key = KEY_CHAPTER_STATE, contentType = CHAPTER_STATE_CONTENT_TYPE) {
            ChapterStateItem(body = body, actions = context.actions)
        }
    }
}

/** The area under the header: the volumes while the switch is on Volumes, else the chapters. */
internal fun LazyListScope.chapterOrVolumeArea(
    state: SeriesUiState,
    context: ChapterAreaContext,
) {
    val merged = context.merged
    if (merged != null && merged.merged) {
        mergedChapterArea(merged, context.nowMillis, context.dateFormats, context.compactRows)
        return
    }
    val volumes = state.volumes
    if (volumes != null && volumes.isShowing) volumeArea(volumes, context) else chapterArea(state.chapters, context)
}

/**
 * The volumes: rows like the chapters', keyed by volume id, or one item saying why there are none. A volume opens through its own
 * event and has no chapter menu, because its marks and downloads belong to the volumes' series and not to the chapters.
 */
internal fun LazyListScope.volumeArea(
    volumes: VolumesState,
    context: ChapterAreaContext,
) {
    if (volumes.rows.isNotEmpty()) {
        items(volumes.rows, key = { "volume:${it.id}" }, contentType = { CHAPTER_CONTENT_TYPE }) { row ->
            ChapterRowItem(
                row = row,
                nowMillis = context.nowMillis,
                dateFormats = context.dateFormats,
                sourceOrdered = false,
                menuLabels = context.menuLabels,
                actions = context.actions,
                compact = context.compactRows,
                canDownload = false,
                onOpen = { context.actions.openVolume(row.id) },
                menuEnabled = false,
            )
        }
    } else {
        item(key = KEY_CHAPTER_STATE, contentType = CHAPTER_STATE_CONTENT_TYPE) {
            VolumeStateItem(volumes = volumes, actions = context.actions)
        }
    }
}

@Composable
private fun VolumeStateItem(
    volumes: VolumesState,
    actions: SeriesActions,
) {
    val modifier = Modifier.fillMaxWidth()
    when {
        volumes.failed -> {
            val label = stringResource(R.string.series_volumes_retry)
            EmptyState(
                icon = Icons.Outlined.CloudOff,
                title = stringResource(R.string.series_volumes_failed_title),
                modifier = modifier,
                body = stringResource(R.string.series_volumes_failed_body),
                action = remember(label, actions) { StateAction(label, actions.retryVolumes) },
            )
        }

        volumes.isLoading -> {
            val label = stringResource(R.string.common_loading)
            Box(modifier = modifier.padding(Dimens.spaceXl), contentAlignment = Alignment.Center) {
                AppSpinner(modifier = Modifier.semantics { contentDescription = label }, color = MaterialTheme.panel.accent.tint)
            }
        }

        else -> {
            EmptyState(
                icon = Icons.AutoMirrored.Outlined.MenuBook,
                title = stringResource(R.string.series_volumes_none_title),
                modifier = modifier,
                body = stringResource(R.string.series_volumes_none_body),
            )
        }
    }
}

@Composable
private fun ChapterStateItem(
    body: ChapterAreaBody,
    actions: SeriesActions,
) {
    val modifier = Modifier.fillMaxWidth()
    when (body) {
        ChapterAreaBody.Loading -> {
            val label = stringResource(R.string.common_loading)
            Box(modifier = modifier.padding(Dimens.spaceXl), contentAlignment = Alignment.Center) {
                AppSpinner(
                    modifier = Modifier.semantics { contentDescription = label },
                    color = MaterialTheme.panel.accent.tint,
                )
            }
        }

        is ChapterAreaBody.Failed -> {
            ErrorState(error = body.error, onRetry = actions.retry, modifier = modifier)
        }

        ChapterAreaBody.NoChapters -> {
            EmptyState(
                icon = Icons.AutoMirrored.Outlined.MenuBook,
                title = stringResource(R.string.series_no_chapters),
                modifier = modifier,
            )
        }

        is ChapterAreaBody.NoMatch -> {
            val label = stringResource(R.string.series_clear_filters)
            EmptyState(
                icon = Icons.Outlined.SearchOff,
                title = stringResource(R.string.series_no_match_title),
                modifier = modifier,
                body = pluralStringResource(R.plurals.series_no_match_count, body.total, body.total),
                action = remember(label, actions) { StateAction(label, actions.clearFilters) },
            )
        }

        // The rows are drawn by the list itself, never by this item.
        ChapterAreaBody.Rows -> {}
    }
}
