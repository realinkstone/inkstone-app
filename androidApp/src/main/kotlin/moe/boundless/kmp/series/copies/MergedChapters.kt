package moe.boundless.kmp.series.copies

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.design.GlassKind
import moe.boundless.core.model.design.TextRole
import moe.boundless.feature.series.copies.ChapterScope
import moe.boundless.feature.series.copies.MergedChapterRow
import moe.boundless.feature.series.copies.SeriesCopiesEvent
import moe.boundless.feature.series.copies.SeriesCopiesUiState
import moe.boundless.kmp.R
import moe.boundless.kmp.series.page.ChapterDateFormats
import moe.boundless.kmp.series.page.ChapterNumber
import moe.boundless.kmp.series.page.ChapterRowRecipes
import moe.boundless.kmp.series.page.ReadCheck
import moe.boundless.kmp.series.page.chapterDateText
import moe.boundless.kmp.series.page.metaLine
import moe.boundless.kmp.settings.SettingsSegment
import moe.boundless.kmp.settings.SettingsSegmented
import moe.boundless.kmp.ui.components.AppSpinner
import moe.boundless.kmp.ui.components.SourceChip
import moe.boundless.kmp.ui.panel.GlassBox
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

private val NoteSpinner = 16.dp

/** The This Source and All Sources switch of the chapter header. */
@Composable
internal fun ChapterScopeSwitch(
    ui: SeriesCopiesUi,
    modifier: Modifier = Modifier,
) {
    SettingsSegmented(
        segments =
            listOf(
                SettingsSegment(
                    ChapterScope.ThisSource,
                    stringResource(R.string.catalogue_scope_this),
                    CopiesTags.SCOPE_THIS,
                ),
                SettingsSegment(
                    ChapterScope.AllSources,
                    stringResource(R.string.catalogue_scope_all),
                    CopiesTags.SCOPE_ALL,
                ),
            ),
        value = ui.state.scope,
        onChange = { scope -> ui.onEvent(SeriesCopiesEvent.SetScope(scope)) },
        modifier = modifier.fillMaxWidth().padding(horizontal = Dimens.screenGutter, vertical = Dimens.spaceS).tag(CopiesTags.SCOPE),
    )
}

/**
 * The All Sources chapter list: a line for what is still loading or failed and how many chapters only other sources have, then one
 * row per chapter number. A tap sends OpenRow, and the shared holder answers with the chapter to open.
 */
internal fun LazyListScope.mergedChapterArea(
    ui: SeriesCopiesUi,
    nowMillis: Long,
    dateFormats: ChapterDateFormats,
    compact: Boolean,
) {
    val state = ui.state
    if (state.extraChapters > 0 || state.loadingLists > 0 || state.failedLists > 0) {
        item(key = "merged:notes", contentType = "merged_notes") { MergedNotes(state) }
    }
    if (state.rows.isEmpty()) {
        if (state.loadingLists == 0) item(key = "merged:empty", contentType = "merged_notes") { EmptyNote() }
        return
    }
    items(state.rows, key = { "merged:${it.id}" }, contentType = { "merged_row" }) { row ->
        MergedChapterRowItem(
            row = row,
            nowMillis = nowMillis,
            dateFormats = dateFormats,
            compact = compact,
            onOpen = { ui.onEvent(SeriesCopiesEvent.OpenRow(row)) },
        )
    }
}

@Composable
private fun noteStyle() =
    MaterialTheme.panel.let { theme -> remember(theme) { theme.typography.style(TextRole.RowSubtitle).copy(color = theme.textMuted) } }

@Composable
private fun MergedNotes(state: SeriesCopiesUiState) {
    val style = noteStyle()
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.screenGutter, vertical = Dimens.spaceXs),
        verticalArrangement = Arrangement.spacedBy(Dimens.spaceXs),
    ) {
        if (state.extraChapters > 0) {
            Text(
                text = pluralStringResource(R.plurals.catalogue_extra_chapters, state.extraChapters, state.extraChapters),
                style = style,
                modifier = Modifier.tag(CopiesTags.EXTRA),
            )
        }
        if (state.loadingLists > 0) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.spaceS)) {
                AppSpinner(modifier = Modifier.size(NoteSpinner), strokeWidth = 2.dp, color = MaterialTheme.panel.accent.tint)
                Text(text = stringResource(R.string.catalogue_lists_loading), style = style, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (state.failedLists > 0) {
            Text(text = pluralStringResource(R.plurals.catalogue_lists_failed, state.failedLists, state.failedLists), style = style)
        }
    }
}

@Composable
private fun EmptyNote() {
    Text(
        text = stringResource(R.string.catalogue_rows_empty),
        style = noteStyle(),
        modifier = Modifier.fillMaxWidth().padding(Dimens.spaceXl),
    )
}

/**
 * One chapter number of the merged list, drawn as a chapter row of the page: number, name, a line with group and date, the check
 * of a chapter read on any copy (the content dims like a read row), and a chevron. A row only another source has carries that
 * source's name in a chip, and "also on" names the other sources that hold the chapter.
 */
@Composable
private fun MergedChapterRowItem(
    row: MergedChapterRow,
    nowMillis: Long,
    dateFormats: ChapterDateFormats,
    compact: Boolean,
    onOpen: () -> Unit,
) {
    val theme = MaterialTheme.panel
    val glass = theme.isGlass
    val titleStyle =
        remember(theme) { theme.typography.style(TextRole.RowLabel).copy(fontSize = ChapterRowRecipes.TITLE_SP.sp, color = theme.text) }
    val metaStyle =
        remember(theme) {
            theme.typography.style(TextRole.RowSubtitle).copy(fontSize = ChapterRowRecipes.META_SP.sp, color = theme.textMuted)
        }
    val openLabel = stringResource(R.string.series_open_chapter)
    val number = row.number
    val numberLabel = number?.let { stringResource(R.string.series_chapter_number, it) }
    val meta = metaLine(row.scanlator, chapterDateText(row.timeEpochMillis, nowMillis, dateFormats))
    val alsoOn = row.alsoOn.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.catalogue_row_also_on, it.joinToString(", ")) }
    val inset = ChapterRowRecipes.paddingDp(glass, compact)
    val alpha = ChapterRowRecipes.contentAlpha(row.read, false)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Dimens.screenGutter, vertical = (ChapterRowRecipes.ROW_GAP_DP / 2).dp),
    ) {
        GlassBox(
            kind = GlassKind.Tile,
            radius = if (glass) PanelRadius.Tile else PanelRadius.Button,
            modifier = Modifier.fillMaxWidth(),
            padding = PaddingValues(),
            elevatedFlat = false,
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .tag(CopiesTags.row(row.id))
                        .clickable(onClickLabel = openLabel, onClick = onOpen)
                        .semantics(mergeDescendants = true) {}
                        .padding(PaddingValues(start = inset[0].dp, top = inset[1].dp, end = inset[2].dp, bottom = inset[3].dp))
                        .then(if (alpha < 1f) Modifier.alpha(alpha) else Modifier),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ChapterRowRecipes.NUMBER_GAP_DP.dp),
            ) {
                if (number != null && numberLabel != null) ChapterNumber(text = number, read = row.read, label = numberLabel)
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = row.label, style = titleStyle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (meta != null) {
                        Text(
                            text = meta,
                            style = metaStyle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = ChapterRowRecipes.META_GAP_DP.dp),
                        )
                    }
                    if (row.elsewhere || alsoOn != null) {
                        Row(
                            modifier = Modifier.padding(top = Dimens.spaceXs),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Dimens.spaceS),
                        ) {
                            if (row.elsewhere) SourceChip(label = row.sourceName)
                            if (alsoOn != null) {
                                Text(
                                    text = alsoOn,
                                    style = metaStyle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                        }
                    }
                }
                if (row.read) ReadCheck()
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(ChapterRowRecipes.CHEVRON_DP.dp),
                    tint = theme.textMuted,
                )
            }
        }
    }
}

private fun previewRow(
    number: String?,
    elsewhere: Boolean,
    read: Boolean,
) = MergedChapterRow(
    id = "r$number$elsewhere",
    chapter = ChapterRef(SeriesRef("alpha", "m"), "c$number"),
    label = "Chapter $number with a rather long name that needs two lines",
    number = number,
    timeEpochMillis = null,
    scanlator = "Group",
    sourceName = "Beta Scans",
    alsoOn = if (elsewhere) emptyList() else listOf("Beta Scans", "Gamma"),
    read = read,
    elsewhere = elsewhere,
)

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun MergedChapterRowPreview() =
    PreviewLooks {
        Column {
            for (row in listOf(previewRow("12", elsewhere = false, read = true), previewRow("13", elsewhere = true, read = false))) {
                MergedChapterRowItem(
                    row = row,
                    nowMillis = 0L,
                    dateFormats =
                        object : ChapterDateFormats {
                            override fun relative(
                                timeMillis: Long,
                                nowMillis: Long,
                            ): String = ""

                            override fun absolute(timeMillis: Long): String = ""
                        },
                    compact = false,
                    onOpen = {},
                )
            }
        }
    }
