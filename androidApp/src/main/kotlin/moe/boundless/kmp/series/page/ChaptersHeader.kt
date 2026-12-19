package moe.boundless.kmp.series.page

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.R
import moe.boundless.kmp.series.SeriesTags
import moe.boundless.kmp.series.copies.ChapterScopeSwitch
import moe.boundless.kmp.series.copies.LocalSeriesCopies
import moe.boundless.kmp.settings.SettingsSegment
import moe.boundless.kmp.settings.SettingsSegmented
import moe.boundless.kmp.ui.components.AppSpinner
import moe.boundless.kmp.ui.panel.IndeterminateTrack
import moe.boundless.kmp.ui.panel.PanelDropdownMenu
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** What the chapter search holds. The text lives in the view and is sent as it changes, so a late state never costs a character. */
@Immutable
internal data class ChapterSearchModel(
    val open: Boolean,
    val text: String,
)

/** What the header's buttons do. Hoisted lambdas, so the header allocates none of its own. */
@Immutable
internal class ChaptersHeaderActions(
    val onToggleSort: () -> Unit,
    val onOpenSearch: () -> Unit,
    val onCloseSearch: () -> Unit,
    val onSearchChange: (String) -> Unit,
    val onOpenFilter: () -> Unit,
    val onDownload: (DownloadChoice) -> Unit = {},
    val onShowVolumes: (Boolean) -> Unit = {},
    val onToggleGrid: () -> Unit = {},
)

private val ProgressSize = 16.dp

/**
 * The Chapters header: "Chapters · 19 of 30" in the title type, the sort, search and filter buttons in the muted ink, a thin bar
 * while rows reload and a small spinner while release dates arrive. The search button turns it into a search field. It is opaque,
 * because in one column it sticks to the top of the list.
 */
@Composable
internal fun ChaptersHeader(
    model: ChaptersHeaderModel,
    search: ChapterSearchModel,
    actions: ChaptersHeaderActions,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    // With another copy that opens, a switch picks this source's chapters or every source's. All Sources has its own count and no controls.
    val copies = LocalSeriesCopies.current?.takeIf { it.state.canMerge }
    val merged = copies?.merged == true
    Column(modifier = modifier.fillMaxWidth().tag(SeriesTags.CHAPTERS_HEADER)) {
        if (copies != null) ChapterScopeSwitch(ui = copies)
        if (merged && copies != null) {
            MergedTitleRow(rows = copies.state.rows.size)
            if (copies.state.loadingLists > 0) IndeterminateTrack(modifier = Modifier.fillMaxWidth())
            return@Column
        }
        val volumes = model.volumes
        if (volumes != null && !search.open) VolumesSwitch(volumes = volumes, onChoose = actions.onShowVolumes)
        if (search.open) {
            SearchRow(search = search, actions = actions)
        } else {
            TitleRow(model = model, actions = actions)
            model.timeLeft?.let { TimeLeftLine(it) }
        }
        if (model.loadingRows) {
            IndeterminateTrack(modifier = Modifier.fillMaxWidth())
        }
    }
}

/** The title row of the All Sources list: "Chapters · N" for the rows, at the height of the title row. */
@Composable
private fun MergedTitleRow(rows: Int) {
    val theme = MaterialTheme.panel
    val titleStyle =
        remember(theme) { theme.typography.style(TextRole.Title).copy(fontSize = HeaderRecipes.TITLE_SP.sp, color = theme.text) }
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = Dimens.screenGutter),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (rows > 0) stringResource(R.string.series_chapters_count, rows) else stringResource(R.string.series_chapters_title),
            style = titleStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() },
        )
    }
}

@Composable
private fun TitleRow(
    model: ChaptersHeaderModel,
    actions: ChaptersHeaderActions,
) {
    val theme = MaterialTheme.panel
    val titleStyle =
        remember(theme) { theme.typography.style(TextRole.Title).copy(fontSize = HeaderRecipes.TITLE_SP.sp, color = theme.text) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = Dimens.screenGutter, end = Dimens.spaceXs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val volumesShown = model.volumes?.showing == true
        Text(
            text = if (volumesShown) volumesCountText(model.volumes?.total ?: 0) else countText(model.count),
            modifier = Modifier.weight(1f).semantics { heading() },
            style = titleStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (model.fillingDates) {
            val label = stringResource(R.string.series_loading_dates)
            AppSpinner(
                modifier = Modifier.padding(horizontal = Dimens.spaceS).size(ProgressSize).semantics { contentDescription = label },
                strokeWidth = 2.dp,
                color = theme.accent.tint,
            )
        }
        if (model.offersGrid && !volumesShown) {
            IconButton(onClick = actions.onToggleGrid, modifier = Modifier.tag(SeriesTags.GRID_TOGGLE)) {
                HeaderIcon(
                    if (model.grid) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                    stringResource(if (model.grid) R.string.series_chapter_grid_off else R.string.series_chapter_grid_on),
                )
            }
        }
        if (model.canDownload && !volumesShown) DownloadButton(hasDownloads = model.hasDownloads, onChoose = actions.onDownload)
        if (model.canSort) SortButton(newestFirst = model.newestFirst, onClick = actions.onToggleSort)
        if (!volumesShown) {
            IconButton(onClick = actions.onOpenSearch, modifier = Modifier.tag(SeriesTags.SEARCH_TOGGLE)) {
                HeaderIcon(Icons.Outlined.Search, stringResource(R.string.series_search_open))
            }
            FilterButton(active = model.narrowing, onClick = actions.onOpenFilter)
        }
    }
}

/** The estimate of the time the unread chapters will take, a muted line under the count. */
@Composable
private fun TimeLeftLine(text: String) {
    val theme = MaterialTheme.panel
    Text(
        text = text,
        style = remember(theme) { theme.typography.style(TextRole.RowSubtitle).copy(color = theme.textMuted) },
        modifier =
            Modifier
                .padding(
                    start = Dimens.screenGutter,
                    end = Dimens.screenGutter,
                    bottom = Dimens.spaceXs,
                ).tag(SeriesTags.TIME_LEFT),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The Chapters and Volumes switch, above the count: the volumes of a title are a second series, so the list below follows the side chosen. */
@Composable
private fun VolumesSwitch(
    volumes: VolumesHeader,
    onChoose: (Boolean) -> Unit,
) {
    SettingsSegmented(
        segments =
            listOf(
                SettingsSegment(false, stringResource(R.string.series_volumes_chapters), SeriesTags.VOLUMES_CHAPTERS),
                SettingsSegment(true, stringResource(R.string.series_volumes_volumes), SeriesTags.VOLUMES_VOLUMES),
            ),
        value = volumes.showing,
        onChange = onChoose,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = Dimens.screenGutter,
                    vertical = Dimens.spaceS,
                ).tag(SeriesTags.VOLUMES_SWITCH),
    )
}

@Composable
private fun volumesCountText(total: Int): String =
    if (total >
        0
    ) {
        stringResource(R.string.series_volumes_count, total)
    } else {
        stringResource(R.string.series_volumes_title)
    }

@Composable
private fun HeaderIcon(
    icon: ImageVector,
    description: String,
) {
    Icon(
        imageVector = icon,
        contentDescription = description,
        tint = MaterialTheme.panel.textMuted,
        modifier = Modifier.size(HeaderRecipes.ICON_DP.dp),
    )
}

@Composable
private fun countText(count: ChapterCountText): String =
    when (count) {
        ChapterCountText.None -> stringResource(R.string.series_chapters_title)
        is ChapterCountText.All -> stringResource(R.string.series_chapters_count, count.total)
        is ChapterCountText.Filtered -> stringResource(R.string.series_chapters_count_filtered, count.shown, count.total)
    }

/** The download button and the menu under it: the next chapters, the unread ones or all of them, and delete when any is saved. */
@Composable
private fun DownloadButton(
    hasDownloads: Boolean,
    onChoose: (DownloadChoice) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = Modifier.tag(SeriesTags.DOWNLOAD_MENU)) {
        HeaderIcon(Icons.Outlined.Download, stringResource(R.string.series_download_menu))
        PanelDropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.tag(SeriesTags.DOWNLOAD_MENU_ITEMS)) {
            for (choice in DownloadChoice.entries) {
                if (choice == DownloadChoice.DeleteAll && !hasDownloads) continue
                key(choice) {
                    DropdownMenuItem(
                        text = { Text(stringResource(choice.labelRes)) },
                        onClick = {
                            open = false
                            onChoose(choice)
                        },
                        modifier = Modifier.tag(choice.tag),
                    )
                }
            }
        }
    }
}

@Composable
private fun SortButton(
    newestFirst: Boolean,
    onClick: () -> Unit,
) {
    val description = stringResource(if (newestFirst) R.string.series_sort_to_oldest else R.string.series_sort_to_newest)
    IconButton(onClick = onClick, modifier = Modifier.tag(SeriesTags.SORT)) {
        HeaderIcon(if (newestFirst) Icons.Outlined.ArrowDownward else Icons.Outlined.ArrowUpward, description)
    }
}

@Composable
private fun FilterButton(
    active: Boolean,
    onClick: () -> Unit,
) {
    val description = stringResource(if (active) R.string.series_filter_active else R.string.series_filter_open)
    IconButton(onClick = onClick, modifier = Modifier.tag(SeriesTags.FILTER)) {
        if (active) {
            BadgedBox(badge = { Badge(containerColor = MaterialTheme.panel.accent.tint) }) {
                HeaderIcon(Icons.Outlined.FilterList, description)
            }
        } else {
            HeaderIcon(Icons.Outlined.FilterList, description)
        }
    }
}

@Composable
private fun SearchRow(
    search: ChapterSearchModel,
    actions: ChaptersHeaderActions,
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    Row(modifier = Modifier.fillMaxWidth().padding(end = Dimens.spaceXs), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = actions.onCloseSearch, modifier = Modifier.tag(SeriesTags.SEARCH_CLOSE)) {
            HeaderIcon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.series_search_close))
        }
        TextField(
            value = search.text,
            onValueChange = actions.onSearchChange,
            modifier = Modifier.weight(1f).focusRequester(focusRequester).tag(SeriesTags.SEARCH_FIELD),
            placeholder = { Text(stringResource(R.string.series_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            singleLine = true,
            colors =
                TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        )
        if (search.text.isNotEmpty()) {
            IconButton(onClick = { actions.onSearchChange("") }, modifier = Modifier.tag(SeriesTags.SEARCH_CLEAR)) {
                HeaderIcon(Icons.Outlined.Close, stringResource(R.string.series_search_clear))
            }
        }
    }
}

private val PreviewActions = ChaptersHeaderActions({}, {}, {}, {}, {})

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun ChaptersHeaderPreview() =
    PreviewLooks {
        ChaptersHeader(
            model =
                ChaptersHeaderModel(
                    count = ChapterCountText.Filtered(19, 30),
                    canSort = true,
                    newestFirst = true,
                    narrowing = true,
                    fillingDates = true,
                    loadingRows = false,
                ),
            search = ChapterSearchModel(open = false, text = ""),
            actions = PreviewActions,
        )
    }

@Preview(name = "Search, all six looks", showBackground = true)
@Composable
private fun ChaptersHeaderSearchPreview() =
    PreviewLooks {
        ChaptersHeader(
            model =
                ChaptersHeaderModel(
                    count = ChapterCountText.All(30),
                    canSort = false,
                    newestFirst = true,
                    narrowing = false,
                    fillingDates = false,
                    loadingRows = true,
                ),
            search = ChapterSearchModel(open = true, text = "12"),
            actions = PreviewActions,
        )
    }
