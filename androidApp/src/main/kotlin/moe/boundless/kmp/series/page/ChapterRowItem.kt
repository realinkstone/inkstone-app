package moe.boundless.kmp.series.page

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.design.GlassKind
import moe.boundless.core.model.design.TextRole
import moe.boundless.feature.series.ChapterRow
import moe.boundless.kmp.R
import moe.boundless.kmp.series.SeriesTags
import moe.boundless.kmp.ui.TestTags
import moe.boundless.kmp.ui.panel.GlassBox
import moe.boundless.kmp.ui.panel.PanelDropdownMenu
import moe.boundless.kmp.ui.panel.ProgressTrack
import moe.boundless.kmp.ui.panel.ProgressTracks
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/**
 * One chapter, as on iPhone: its number, its name, the lock with the source's own countdown for an early access chapter, a line
 * with the volume, group and date, a thin bar when the reader stopped partway, then a check for a chapter already read, the
 * download and a chevron. In Normal the row is a flat bordered card of the button radius; in Liquid Glass it is a painted tile (never a real glass
 * shape in a long lazy list). A chapter that is read dims its content to 55 percent and never the card, and the row Continue opens
 * has a ring in the accent. [nowMillis] and [dateFormats] are hoisted so that every row of a list agrees on "now" and none builds a
 * formatter. A tap opens the chapter, a long press opens the menu of [ChapterRowRules.items] ([sourceOrdered] is the list of a
 * novel, which keeps the source's order) and a screen reader gets the same entries as actions. All of it goes through [actions]
 * and [menuLabels]. [compact] trims the padding, as the roomy two pane list does.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChapterRowItem(
    row: ChapterRow,
    nowMillis: Long,
    dateFormats: ChapterDateFormats,
    sourceOrdered: Boolean,
    menuLabels: ChapterMenuLabels,
    actions: SeriesActions,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    canDownload: Boolean = false,
    /** What a tap does when it is not the chapter open: a volume opens through its own event. */
    onOpen: (() -> Unit)? = null,
    /** False for a volume, whose marks and downloads are not the chapter menu's to change. */
    menuEnabled: Boolean = true,
) {
    val theme = MaterialTheme.panel
    val glass = theme.isGlass
    val openLabel = stringResource(R.string.series_open_chapter)
    val number = row.numberText.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.series_chapter_number, it) }
    val volume = row.volume?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.series_chapter_volume, it) }
    val meta = metaLine(volume, row.scanlator, chapterDateText(row.timeEpochMillis, nowMillis, dateFormats))
    val resumeLabel = stringResource(R.string.series_chapter_resume)
    val barFraction = ChapterRowRules.barFraction(row.progressFraction)
    val contentAlpha = ChapterRowRecipes.contentAlpha(row.isRead, row.isResume)
    var menuOpen by remember { mutableStateOf(false) }
    val accessibilityActions =
        remember(row, sourceOrdered, canDownload, menuLabels, actions, menuEnabled) {
            if (!menuEnabled) return@remember emptyList()
            ChapterRowRules.menuFor(row, sourceOrdered, canDownload).filter { it.enabled }.map { item ->
                CustomAccessibilityAction(menuLabels.of(item.action)) {
                    actions.chapterMenu(item.action, row)
                    true
                }
            }
        }
    val inset = ChapterRowRecipes.paddingDp(glass, compact)
    val shape = if (glass) theme.shapes.tile else theme.shapes.button
    val ring =
        if (row.isResume) Modifier.border(ChapterRowRecipes.RESUME_RIM_DP.dp, theme.accent.tint, shape) else Modifier
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = Dimens.screenGutter, vertical = (ChapterRowRecipes.ROW_GAP_DP / 2).dp),
    ) {
        val canMarkUpTo = ChapterRowRules.canMarkUpTo(row, sourceOrdered)
        ChapterSwipe(
            leading = ChapterSwipeRules.leading(row.isRead),
            trailing = ChapterSwipeRules.trailing(canMarkUpTo),
            label = menuLabels::of,
            shape = shape,
            enabled = menuEnabled,
            onAction = { action -> actions.chapterMenu(action, row) },
        ) {
            GlassBox(
                kind = GlassKind.Tile,
                radius = if (glass) PanelRadius.Tile else PanelRadius.Button,
                modifier = Modifier.fillMaxWidth().then(ring),
                padding = PaddingValues(),
                elevatedFlat = false,
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .tag(TestTags.chapterRow(row.id))
                            .combinedClickable(
                                onClickLabel = openLabel,
                                onLongClickLabel = menuLabels.longClick,
                                onClick = { if (onOpen != null) onOpen() else actions.openChapter(row.id) },
                                onLongClick = if (menuEnabled) ({ menuOpen = true }) else null,
                            ).semantics {
                                customActions = accessibilityActions
                                if (row.isResume) stateDescription = resumeLabel
                            }.padding(PaddingValues(start = inset[0].dp, top = inset[1].dp, end = inset[2].dp, bottom = inset[3].dp)),
                ) {
                    RowContent(
                        row = row,
                        number = number,
                        meta = meta,
                        barFraction = barFraction,
                        modifier = if (contentAlpha < 1f) Modifier.alpha(contentAlpha) else Modifier,
                    )
                }
            }
        }
        if (menuOpen) {
            RowMenu(
                row = row,
                sourceOrdered = sourceOrdered,
                canDownload = canDownload,
                actions = actions,
                onDismiss = { menuOpen = false },
            )
        }
    }
}

/** The number, the name and its lines, then the read check, the download and a chevron. [modifier] carries the dimming of a read row. */
@Composable
private fun RowContent(
    row: ChapterRow,
    number: String?,
    meta: String?,
    barFraction: Float?,
    modifier: Modifier,
) {
    val theme = MaterialTheme.panel
    val titleStyle =
        remember(theme) { theme.typography.style(TextRole.RowLabel).copy(fontSize = ChapterRowRecipes.TITLE_SP.sp, color = theme.text) }
    val metaStyle =
        remember(
            theme,
        ) { theme.typography.style(TextRole.RowSubtitle).copy(fontSize = ChapterRowRecipes.META_SP.sp, color = theme.textMuted) }
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ChapterRowRecipes.NUMBER_GAP_DP.dp),
    ) {
        if (number != null) RowNumber(row = row, label = number)
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = row.title,
                    style = titleStyle,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (row.isStarred) {
                    Spacer(Modifier.width(ChapterRowRecipes.STAR_GAP_DP.dp))
                    ChapterStarMark(Modifier.tag(SeriesTags.chapterStar(row.id)))
                }
            }
            val countdown = row.lockedCountdown
            if (countdown != null) LockLine(countdown, metaStyle, Modifier.padding(top = ChapterRowRecipes.META_GAP_DP.dp))
            if (meta != null) {
                Text(
                    text = meta,
                    style = metaStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = ChapterRowRecipes.META_GAP_DP.dp),
                )
            }
            if (barFraction != null) {
                val description = stringResource(R.string.series_chapter_progress, ChapterRowRules.barPercent(row.progressFraction))
                ProgressTrack(
                    fraction = barFraction,
                    height = ProgressTracks.thinHeight,
                    modifier =
                        Modifier
                            .padding(top = ChapterRowRecipes.BAR_GAP_DP.dp)
                            .tag(SeriesTags.chapterProgress(row.id))
                            .semantics { contentDescription = description },
                )
            }
        }
        if (row.isRead) ReadCheck()
        val download = row.download
        if (download != null) ChapterDownloadMark(download, Modifier.tag(SeriesTags.chapterDownload(row.id)))
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.size(ChapterRowRecipes.CHEVRON_DP.dp),
            tint = theme.textMuted,
        )
    }
}

/**
 * The number before the name: in Normal 12 bold in a 36 box; in Liquid Glass a large numeral in the brand gradient, quiet once
 * read. Its figures are tabular, so the numbers of a list line up. A screen reader hears [label] ("Ch. 12").
 */
@Composable
private fun RowNumber(
    row: ChapterRow,
    label: String,
) = ChapterNumber(text = row.numberText, read = row.isRead, label = label)

/** The number of a chapter row as [RowNumber] draws it, for any list of chapters: [text] drawn, [read] quiets it, [label] is spoken. */
@Composable
internal fun ChapterNumber(
    text: String,
    read: Boolean,
    label: String,
) {
    val theme = MaterialTheme.panel
    val glass = theme.isGlass
    val style =
        remember(theme, text.length, read) {
            val size = ChapterRowRecipes.numberSp(glass, text.length)
            val sized =
                theme.typography.style(TextRole.RowLabel).copy(
                    fontSize = size.sp,
                    fontWeight = if (glass) FontWeight.ExtraBold else FontWeight.Bold,
                    lineHeight = size.sp,
                    letterSpacing = if (glass) ChapterRowRecipes.NUMERAL_TRACKING_SP.sp else 0.sp,
                    fontFeatureSettings = "tnum",
                )
            when {
                !glass -> sized.copy(color = theme.text)
                read -> sized.copy(color = Color(theme.look.surface.glassInk(ChapterRowRecipes.READ_NUMERAL_ALPHA)))
                else -> sized.copy(brush = Brush.horizontalGradient(theme.accent.brand.let { if (it.size > 2) it.drop(1) else it }))
            }
        }
    val described = Modifier.semantics { contentDescription = label }
    if (glass) {
        Text(
            text = text,
            style = style,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier = described.width(ChapterRowRecipes.NUMERAL_WIDTH_DP.dp),
        )
    } else {
        Box(modifier = described.size(ChapterRowRecipes.NUMBER_BOX_DP.dp), contentAlignment = Alignment.Center) {
            Text(text = text, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
        }
    }
}

/** The context menu of a row. It opens over the row and closes on any pick or a tap outside. */
@Composable
private fun RowMenu(
    row: ChapterRow,
    sourceOrdered: Boolean,
    canDownload: Boolean,
    actions: SeriesActions,
    onDismiss: () -> Unit,
) {
    PanelDropdownMenu(expanded = true, onDismissRequest = onDismiss, modifier = Modifier.tag(SeriesTags.ROW_MENU)) {
        for (item in ChapterRowRules.menuFor(row, sourceOrdered, canDownload)) {
            key(item.action) {
                DropdownMenuItem(
                    text = { Text(stringResource(item.action.labelRes)) },
                    enabled = item.enabled,
                    onClick = {
                        onDismiss()
                        actions.chapterMenu(item.action, row)
                    },
                    modifier = Modifier.tag(item.action.tag),
                )
            }
        }
    }
}

/** The gold star beside the name of a chapter the reader starred. */
@Composable
private fun ChapterStarMark(modifier: Modifier = Modifier) {
    Icon(
        imageVector = Icons.Filled.Star,
        contentDescription = stringResource(R.string.series_chapter_starred),
        modifier = modifier.size(ChapterRowRecipes.STAR_DP.dp),
        tint = Color(ChapterRowRecipes.STAR_ARGB),
    )
}

/** The check of a chapter already read, at the end of its row. */
@Composable
internal fun ReadCheck() {
    Icon(
        imageVector = Icons.Filled.CheckCircle,
        contentDescription = stringResource(R.string.series_chapter_read),
        modifier = Modifier.size(ChapterRowRecipes.ICON_DP.dp),
        tint = MaterialTheme.panel.textMuted,
    )
}

/** A lock and the source's own countdown text, such as "5h 3m", under the name. The text is the source's, so it is not parsed. */
@Composable
private fun LockLine(
    countdown: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.spaceXs)) {
        Icon(
            imageVector = Icons.Outlined.Lock,
            contentDescription = stringResource(R.string.series_chapter_locked),
            modifier = Modifier.size(ChapterRowRecipes.LOCK_DP.dp),
            tint = MaterialTheme.panel.textMuted,
        )
        Text(text = stringResource(R.string.series_unlocks_in, countdown), style = style, maxLines = 1)
    }
}

private object PreviewFormats : ChapterDateFormats {
    override fun relative(
        timeMillis: Long,
        nowMillis: Long,
    ): String = "3 days ago"

    override fun absolute(timeMillis: Long): String = "Oct 3, 2026"
}

private val PreviewLabels =
    ChapterMenuLabels(
        markRead = "Mark as read",
        markUnread = "Mark as unread",
        markUpTo = "Mark read up to here",
        longClick = "Chapter actions",
        star = "Star chapter",
        unstar = "Remove star",
        download = "Download",
        cancelDownload = "Cancel download",
        deleteDownload = "Delete download",
    )

internal fun previewRow(
    id: String,
    title: String = "Chapter $id",
    isRead: Boolean = false,
    isResume: Boolean = false,
    locked: String? = null,
    progress: Double = 0.0,
    isStarred: Boolean = false,
): ChapterRow =
    ChapterRow(
        id = id,
        title = title,
        numberText = id,
        timeEpochMillis = 1L,
        scanlator = "Alpha Group",
        volume = "2",
        isRead = isRead,
        lockedCountdown = locked,
        isResume = isResume,
        progressFraction = progress,
        isStarred = isStarred,
    )

@Composable
private fun PreviewRow(row: ChapterRow) {
    ChapterRowItem(
        row = row,
        nowMillis = 2L,
        dateFormats = PreviewFormats,
        sourceOrdered = false,
        menuLabels = PreviewLabels,
        actions = SeriesActions {},
    )
}

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun ChapterRowItemPreview() =
    PreviewLooks {
        Column {
            PreviewRow(previewRow("12", isResume = true, progress = 0.45))
            PreviewRow(previewRow("11", isRead = true))
            PreviewRow(previewRow("13", locked = "5h 3m", isStarred = true))
            PreviewRow(previewRow("14", title = "A chapter with a very long name that needs two lines to be read in full"))
        }
    }

/**
 * One chapter as a cell of the grid, where the page is wide: its number large, the date under it, the marks a row has (read, resume,
 * progress, download) and the row's own menu on a long press. A read chapter dims its content, never the cell.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChapterGridCell(
    row: ChapterRow,
    nowMillis: Long,
    dateFormats: ChapterDateFormats,
    sourceOrdered: Boolean,
    menuLabels: ChapterMenuLabels,
    actions: SeriesActions,
    modifier: Modifier = Modifier,
    canDownload: Boolean = false,
) {
    val theme = MaterialTheme.panel
    val glass = theme.isGlass
    val openLabel = stringResource(R.string.series_open_chapter)
    var menuOpen by remember { mutableStateOf(false) }
    val date = chapterDateText(row.timeEpochMillis, nowMillis, dateFormats)
    val barFraction = ChapterRowRules.barFraction(row.progressFraction)
    val contentAlpha = ChapterRowRecipes.contentAlpha(row.isRead, row.isResume)
    val shape = if (glass) theme.shapes.tile else theme.shapes.button
    val ring = if (row.isResume) Modifier.border(ChapterRowRecipes.RESUME_RIM_DP.dp, theme.accent.tint, shape) else Modifier
    Box(modifier = modifier) {
        GlassBox(
            kind = GlassKind.Tile,
            radius = if (glass) PanelRadius.Tile else PanelRadius.Button,
            modifier = Modifier.fillMaxWidth().then(ring),
            padding = PaddingValues(),
            elevatedFlat = false,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 78.dp)
                        .tag(TestTags.chapterRow(row.id))
                        .combinedClickable(
                            onClickLabel = openLabel,
                            onLongClickLabel = menuLabels.longClick,
                            onClick = { actions.openChapter(row.id) },
                            onLongClick = { menuOpen = true },
                        ).padding(12.dp)
                        .then(if (contentAlpha < 1f) Modifier.alpha(contentAlpha) else Modifier),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = row.numberText.ifEmpty { row.title },
                        style =
                            theme.typography
                                .style(
                                    TextRole.Title,
                                ).copy(fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = theme.text),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (row.isRead) ReadCheck()
                    if (row.isStarred) ChapterStarMark(Modifier.tag(SeriesTags.chapterStar(row.id)))
                    row.download?.let { ChapterDownloadMark(it, Modifier.tag(SeriesTags.chapterDownload(row.id))) }
                }
                val metaStyle = theme.typography.style(TextRole.RowSubtitle).copy(fontSize = 12.sp, color = theme.textMuted)
                if (row.numberText.isNotEmpty() && row.title != row.numberText) {
                    Text(row.title, style = metaStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                date?.let { Text(it, style = metaStyle, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                row.lockedCountdown?.let { LockLine(it, metaStyle) }
                if (barFraction != null) ProgressTrack(fraction = barFraction, height = ProgressTracks.thinHeight)
            }
        }
        if (menuOpen) {
            RowMenu(
                row = row,
                sourceOrdered = sourceOrdered,
                canDownload = canDownload,
                actions = actions,
                onDismiss = { menuOpen = false },
            )
        }
    }
}
