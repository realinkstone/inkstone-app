package moe.boundless.ui.app.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import moe.boundless.core.model.reader.ChapterOrder
import moe.boundless.core.model.reader.PageThumbAspect
import moe.boundless.core.model.reader.PageThumbSize
import moe.boundless.feature.reader.ChapterPagesState
import moe.boundless.feature.reader.ChapterPagesView
import moe.boundless.feature.reader.ChapterSheetRow
import moe.boundless.feature.reader.ChapterSheetState
import moe.boundless.feature.reader.ChapterSheetTab
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.rsheet_cancel
import moe.boundless.ui.app.resources.rsheet_chapters
import moe.boundless.ui.app.resources.rsheet_clear
import moe.boundless.ui.app.resources.rsheet_count_of
import moe.boundless.ui.app.resources.rsheet_current
import moe.boundless.ui.app.resources.rsheet_done
import moe.boundless.ui.app.resources.rsheet_hide_read
import moe.boundless.ui.app.resources.rsheet_latest
import moe.boundless.ui.app.resources.rsheet_locked
import moe.boundless.ui.app.resources.rsheet_mark_confirm
import moe.boundless.ui.app.resources.rsheet_mark_message
import moe.boundless.ui.app.resources.rsheet_mark_title
import moe.boundless.ui.app.resources.rsheet_mark_up_to
import moe.boundless.ui.app.resources.rsheet_next
import moe.boundless.ui.app.resources.rsheet_no_match
import moe.boundless.ui.app.resources.rsheet_no_match_body
import moe.boundless.ui.app.resources.rsheet_number
import moe.boundless.ui.app.resources.rsheet_open_chapter
import moe.boundless.ui.app.resources.rsheet_order_newest
import moe.boundless.ui.app.resources.rsheet_order_oldest
import moe.boundless.ui.app.resources.rsheet_page
import moe.boundless.ui.app.resources.rsheet_pages
import moe.boundless.ui.app.resources.rsheet_pages_empty
import moe.boundless.ui.app.resources.rsheet_pages_empty_body
import moe.boundless.ui.app.resources.rsheet_pages_failed
import moe.boundless.ui.app.resources.rsheet_pages_failed_body
import moe.boundless.ui.app.resources.rsheet_pages_loading
import moe.boundless.ui.app.resources.rsheet_pages_locked
import moe.boundless.ui.app.resources.rsheet_pages_text
import moe.boundless.ui.app.resources.rsheet_pages_text_body
import moe.boundless.ui.app.resources.rsheet_previous
import moe.boundless.ui.app.resources.rsheet_retry
import moe.boundless.ui.app.resources.rsheet_search
import moe.boundless.ui.app.resources.rsheet_shape
import moe.boundless.ui.app.resources.rsheet_shape_portrait
import moe.boundless.ui.app.resources.rsheet_shape_square
import moe.boundless.ui.app.resources.rsheet_shape_tall
import moe.boundless.ui.app.resources.rsheet_size
import moe.boundless.ui.app.resources.rsheet_size_large
import moe.boundless.ui.app.resources.rsheet_size_medium
import moe.boundless.ui.app.resources.rsheet_size_small
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

/** Test tags of the chapter sheet. */
public object ChapterSheetTags {
    public const val SHEET: String = "reader_chapter_sheet"
    public const val SEARCH: String = "reader_chapter_search"
    public const val LIST: String = "reader_chapter_list"
    public const val GRID: String = "reader_pages_grid"
    public const val MARK_UP_TO: String = "reader_chapter_mark_up_to"
    public const val LATEST: String = "reader_chapter_latest"

    public fun row(id: String): String = "reader_chapter_row_$id"

    public fun page(index: Int): String = "reader_pages_page_$index"
}

/**
 * The reader's chapter sheet in Mint: the chapters with their own search, Hide Read and Mark Read Up To Here, and the Pages tab, the
 * pages of any chapter as thumbnails. [current] is the chapter on screen. Every choice goes out as a [ReaderEvent].
 */
@Composable
public fun MintChapterSheet(
    sheet: ChapterSheetState,
    current: String?,
    onEvent: (ReaderEvent) -> Unit,
    animate: Boolean = true,
) {
    var asking by remember { mutableStateOf<ChapterSheetRow?>(null) }
    MintSheet(
        { onEvent(ReaderEvent.CloseSheet) },
        Modifier.testTag(ChapterSheetTags.SHEET),
        stringResource(if (sheet.tab == ChapterSheetTab.Pages) Res.string.rsheet_pages else Res.string.rsheet_chapters),
        stringResource(Res.string.rsheet_done),
        animate,
        scrolls = false,
    ) {
        val tabs = mapOf(ChapterSheetTab.Chapters to Res.string.rsheet_chapters, ChapterSheetTab.Pages to Res.string.rsheet_pages)
        val names = tabs.mapValues { stringResource(it.value) }
        MintChoices(
            ChapterSheetTab.entries,
            sheet.tab,
            { names.getValue(it) },
            { if (it != sheet.tab) onEvent(ReaderEvent.SheetTab(it)) },
            Modifier.padding(top = 10.dp, bottom = 6.dp),
        )
        if (sheet.tab == ChapterSheetTab.Pages) {
            PagesTab(sheet, onEvent)
        } else {
            ChaptersTab(sheet, current, onEvent) { asking = it }
        }
    }
    asking?.let { row ->
        MintDialog(
            stringResource(Res.string.rsheet_mark_title),
            { asking = null },
            message = stringResource(Res.string.rsheet_mark_message, row.label),
            animate = animate,
        ) {
            MintTextAction(stringResource(Res.string.rsheet_cancel), { asking = null })
            MintTextAction(
                stringResource(Res.string.rsheet_mark_confirm),
                {
                    asking = null
                    onEvent(ReaderEvent.MarkReadUpTo(row.chapterId))
                },
                tone = MintTone.Accent,
            )
        }
    }
}

@Composable
private fun ColumnScope.ChaptersTab(
    sheet: ChapterSheetState,
    current: String?,
    onEvent: (ReaderEvent) -> Unit,
    onAskMark: (ChapterSheetRow) -> Unit,
) {
    MintTextField(
        sheet.query,
        { onEvent(ReaderEvent.SheetQuery(it)) },
        placeholder = stringResource(Res.string.rsheet_search),
        fieldModifier = Modifier.testTag(ChapterSheetTags.SEARCH),
        trailing =
            if (sheet.query.isEmpty()) {
                null
            } else {
                { MintTextAction(stringResource(Res.string.rsheet_clear), { onEvent(ReaderEvent.SheetQuery("")) }) }
            },
    )
    MintToggleRow(stringResource(Res.string.rsheet_hide_read), sheet.hideRead, { onEvent(ReaderEvent.SheetHideRead(it)) })
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        MonoLabel(
            stringResource(if (sheet.order == ChapterOrder.NewestFirst) Res.string.rsheet_order_newest else Res.string.rsheet_order_oldest),
            Modifier.weight(1f),
        )
        val latest = sheet.latestChapterId
        if (latest != null && latest != current) {
            MintTextAction(
                stringResource(Res.string.rsheet_latest),
                { onEvent(ReaderEvent.OpenChapterOf(latest)) },
                Modifier.testTag(ChapterSheetTags.LATEST),
            )
        }
    }
    val here = sheet.rows.getOrNull(sheet.currentRow)
    if (here != null) {
        MintTextAction(
            stringResource(Res.string.rsheet_mark_up_to),
            { onAskMark(here) },
            Modifier.padding(bottom = 4.dp).testTag(ChapterSheetTags.MARK_UP_TO),
            tone = MintTone.Accent,
        )
    }
    if (sheet.rows.isEmpty()) {
        Column(Modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            MintBody(stringResource(Res.string.rsheet_no_match), color = MintColors.Bone)
            MintBody(stringResource(Res.string.rsheet_no_match_body), color = MintColors.Dim)
        }
        return
    }
    val list = rememberLazyListState((sheet.currentRow - 3).coerceAtLeast(0))
    LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag(ChapterSheetTags.LIST), state = list) {
        itemsIndexed(sheet.rows, key = { _, row -> row.chapterId }) { _, row ->
            ChapterRow(row) { onEvent(ReaderEvent.OpenChapterOf(row.chapterId)) }
        }
    }
}

// One chapter: its number in mono, the name in the body face, dimmed once read, the one on screen in the accent with a bar at the start.
@Composable
private fun ChapterRow(
    row: ChapterSheetRow,
    onOpen: () -> Unit,
) {
    val fonts = LocalMintFonts.current
    val accent = LocalMintAccent.current
    val number = row.numberText.takeIf { it.isNotBlank() }?.let { stringResource(Res.string.rsheet_number, it) }
    val date = row.timeEpochMillis?.let(::dateOf)
    val locked = row.lockedCountdown?.let { stringResource(Res.string.rsheet_locked, it) }
    val meta = listOfNotNull(number, date, row.scanlator?.takeIf { it.isNotBlank() }, locked).joinToString(" · ")
    val nowReading = stringResource(Res.string.rsheet_current)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onOpen)
            .semantics(mergeDescendants = true) {
                selected = row.isCurrent
                if (row.isCurrent) contentDescription = "${row.label}, $nowReading"
            }.testTag(ChapterSheetTags.row(row.chapterId)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(3.dp).height(32.dp).background(if (row.isCurrent) accent else MintColors.Page.copy(alpha = 0f)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
            BasicText(
                row.label,
                style =
                    MintType.body(fonts).copy(
                        color =
                            when {
                                row.isCurrent -> accent
                                row.isRead -> MintColors.Dim
                                else -> MintColors.Bone
                            },
                    ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (meta.isNotEmpty()) MonoLabel(meta, Modifier.padding(top = 2.dp))
        }
        if (row.isCurrent) MonoLabel(nowReading, color = accent)
    }
    Box(Modifier.fillMaxWidth().height(MintMetrics.Hairline).background(MintColors.Line))
}

// The release day as YYYY-MM-DD (UTC), from the days since 1970 (civil from days).
private fun dateOf(millis: Long): String {
    val z = millis.floorDiv(86_400_000L) + 719_468L
    val era = z.floorDiv(146_097L)
    val doe = z - era * 146_097L
    val yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val day = doy - (153 * mp + 2) / 5 + 1
    val month = if (mp < 10) mp + 3 else mp - 9
    val year = yoe + era * 400 + if (month <= 2) 1 else 0
    return "$year-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"
}

@Composable
private fun ColumnScope.PagesTab(
    sheet: ChapterSheetState,
    onEvent: (ReaderEvent) -> Unit,
) {
    val view = sheet.pages
    if (view == null) {
        Centred { MintSpinner() }
        return
    }
    Stepper(view, onEvent)
    ThumbOptions(sheet, onEvent)
    when (val state = view.state) {
        ChapterPagesState.Loading -> {
            Centred {
                MintSpinner()
                MonoLabel(stringResource(Res.string.rsheet_pages_loading), Modifier.padding(top = 12.dp))
            }
        }

        ChapterPagesState.Text -> {
            Message(stringResource(Res.string.rsheet_pages_text), stringResource(Res.string.rsheet_pages_text_body)) {
                MintTextAction(stringResource(Res.string.rsheet_open_chapter), { onEvent(ReaderEvent.OpenChapterOf(view.chapterId)) })
            }
        }

        ChapterPagesState.Empty -> {
            Message(stringResource(Res.string.rsheet_pages_empty), stringResource(Res.string.rsheet_pages_empty_body))
        }

        is ChapterPagesState.Locked -> {
            val left = rememberCountdown(state.unlockAtEpochMillis)
            Message(stringResource(Res.string.rsheet_pages_locked), stringResource(Res.string.rsheet_locked, left))
        }

        is ChapterPagesState.Failed -> {
            Message(stringResource(Res.string.rsheet_pages_failed), stringResource(Res.string.rsheet_pages_failed_body)) {
                MintTextAction(stringResource(Res.string.rsheet_retry), { onEvent(ReaderEvent.SheetRetryPages) }, tone = MintTone.Accent)
            }
        }

        is ChapterPagesState.Ready -> {
            Grid(view, state, sheet.thumbSize, sheet.thumbAspect, onEvent)
        }
    }
}

// The chapter the tab is on, "3 of 40", and the step to the listed chapter before and after it.
@Composable
private fun Stepper(
    view: ChapterPagesView,
    onEvent: (ReaderEvent) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        MintTextAction(
            "‹",
            { onEvent(ReaderEvent.SheetStepPages(forward = false)) },
            enabled = view.previousId != null,
            description = stringResource(Res.string.rsheet_previous),
        )
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText(
                view.label,
                style = MintType.body(LocalMintFonts.current).copy(color = MintColors.Bone),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            MonoLabel(stringResource(Res.string.rsheet_count_of, view.position, view.count))
        }
        MintTextAction(
            "›",
            { onEvent(ReaderEvent.SheetStepPages(forward = true)) },
            enabled = view.nextId != null,
            description = stringResource(Res.string.rsheet_next),
        )
    }
}

@Composable
private fun ThumbOptions(
    sheet: ChapterSheetState,
    onEvent: (ReaderEvent) -> Unit,
) {
    val sizes =
        mapOf(
            PageThumbSize.Small to stringResource(Res.string.rsheet_size_small),
            PageThumbSize.Medium to stringResource(Res.string.rsheet_size_medium),
            PageThumbSize.Large to stringResource(Res.string.rsheet_size_large),
        )
    val shapes =
        mapOf(
            PageThumbAspect.Tall to stringResource(Res.string.rsheet_shape_tall),
            PageThumbAspect.Portrait to stringResource(Res.string.rsheet_shape_portrait),
            PageThumbAspect.Square to stringResource(Res.string.rsheet_shape_square),
        )
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            MonoLabel(stringResource(Res.string.rsheet_size))
            MintChoices(PageThumbSize.entries, sheet.thumbSize, { sizes.getValue(it) }, { onEvent(ReaderEvent.SheetThumbSize(it)) })
        }
        Column(Modifier.weight(1f)) {
            MonoLabel(stringResource(Res.string.rsheet_shape))
            MintChoices(PageThumbAspect.entries, sheet.thumbAspect, { shapes.getValue(it) }, { onEvent(ReaderEvent.SheetThumbAspect(it)) })
        }
    }
}

@Composable
private fun ColumnScope.Grid(
    view: ChapterPagesView,
    state: ChapterPagesState.Ready,
    size: PageThumbSize,
    aspect: PageThumbAspect,
    onEvent: (ReaderEvent) -> Unit,
) {
    val cover = LocalCover.current
    val accent = LocalMintAccent.current
    LazyVerticalGrid(
        GridCells.Adaptive(size.maxTileWidth.dp * 0.8f),
        Modifier.weight(1f).fillMaxWidth().testTag(ChapterSheetTags.GRID),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(state.pages) { index, ref ->
            val on = index == state.currentPage
            val name = stringResource(Res.string.rsheet_page, index + 1)
            Column(
                Modifier
                    .clickable { onEvent(ReaderEvent.OpenChapterOf(view.chapterId, index)) }
                    .semantics(mergeDescendants = true) {
                        selected = on
                        contentDescription = name
                    }.testTag(ChapterSheetTags.page(index)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspect.ratio.toFloat())
                        .background(MintColors.Page)
                        .border(if (on) 2.dp else MintMetrics.Hairline, if (on) accent else MintColors.Line),
                ) { cover(ref, false, Modifier.fillMaxSize()) }
                MonoLabel((index + 1).toString(), Modifier.padding(top = 4.dp), if (on) accent else MintColors.Dim)
            }
        }
    }
}

@Composable
private fun ColumnScope.Centred(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.weight(1f).fillMaxWidth(), Arrangement.Center, Alignment.CenterHorizontally, content = content)
}

@Composable
private fun ColumnScope.Message(
    title: String,
    body: String,
    action: (@Composable () -> Unit)? = null,
) {
    Centred {
        MintBody(title, color = MintColors.Bone)
        MintBody(body, Modifier.padding(top = 4.dp), color = MintColors.Dim)
        if (action != null) Box(Modifier.padding(top = 12.dp)) { action() }
    }
}

// The time left to [until] as "2h 05m", or "4m 10s" under an hour, ticking each second.
@Composable
private fun rememberCountdown(until: Long): String {
    var now by remember { mutableLongStateOf(Clock.System.now().toEpochMilliseconds()) }
    LaunchedEffect(until) {
        while (now < until) {
            delay(1_000)
            now = Clock.System.now().toEpochMilliseconds()
        }
    }
    val seconds = ((until - now) / 1_000).coerceAtLeast(0)
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "${h}h ${m.toString().padStart(2, '0')}m" else "${m}m ${s.toString().padStart(2, '0')}s"
}
