package app.inkstone.ios.reader

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.inkstone.ios.RemoteImage
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkButton
import app.inkstone.ui.ink.InkButtonKind
import app.inkstone.ui.ink.InkIconButton
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkPillTabs
import app.inkstone.ui.ink.InkSearchField
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkSwitch
import app.inkstone.ui.ink.InkText
import moe.boundless.core.model.reader.PageThumbAspect
import moe.boundless.core.model.reader.PageThumbSize
import moe.boundless.feature.reader.ChapterPagesState
import moe.boundless.feature.reader.ChapterPagesView
import moe.boundless.feature.reader.ChapterSheetRow
import moe.boundless.feature.reader.ChapterSheetState
import moe.boundless.feature.reader.ChapterSheetTab
import moe.boundless.feature.reader.ReaderEvent

/** The chapter sheet: the Chapters tab (search, hide read, the list) and the Pages tab (the pages of one chapter as thumbnails). */
@Composable
internal fun ChapterSheet(
    sheet: ChapterSheetState,
    insets: PaddingValues,
    send: (ReaderEvent) -> Unit,
) {
    SheetFrame("Chapters", insets, { send(ReaderEvent.CloseSheet) }, scroll = false) {
        val tabs = ChapterSheetTab.entries
        InkPillTabs(listOf("Chapters", "Pages"), tabs.indexOf(sheet.tab), {
            send(ReaderEvent.SheetTab(tabs[it]))
        }, Modifier.padding(vertical = 10.dp))
        when (sheet.tab) {
            ChapterSheetTab.Chapters -> ChaptersTab(sheet, send)
            ChapterSheetTab.Pages -> PagesTab(sheet, send)
        }
    }
}

@Composable
private fun ChaptersTab(
    sheet: ChapterSheetState,
    send: (ReaderEvent) -> Unit,
) {
    var asking by remember { mutableStateOf<ChapterSheetRow?>(null) }
    val list = rememberLazyListState()
    LaunchedEffect(sheet.currentRow) { if (sheet.currentRow > 0) list.scrollToItem((sheet.currentRow - 2).coerceAtLeast(0)) }
    Box(Modifier.fillMaxSize()) {
        ChapterList(sheet, list, send) { asking = it }
        AskMarkRead(asking, send) { asking = null }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChapterList(
    sheet: ChapterSheetState,
    list: androidx.compose.foundation.lazy.LazyListState,
    send: (ReaderEvent) -> Unit,
    onAsk: (ChapterSheetRow) -> Unit,
) {
    Column {
        InkSearchField(sheet.query, { send(ReaderEvent.SheetQuery(it)) }, "Search chapters", Modifier.padding(horizontal = InkSpace.Gutter))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = InkSpace.Gutter, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText("Hide read chapters", Modifier.weight(1f), style = InkText.title())
            InkSwitch(sheet.hideRead, { send(ReaderEvent.SheetHideRead(it)) })
        }
        sheet.latestChapterId?.let { latest ->
            Box(Modifier.padding(horizontal = InkSpace.Gutter, vertical = 4.dp)) {
                InkButton("Jump to latest chapter", { send(ReaderEvent.OpenChapterOf(latest)) }, kind = InkButtonKind.Ghost)
            }
        }
        if (sheet.rows.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                BasicText("No chapters match", style = InkText.title())
                BasicText("Try a different search term.", style = InkText.small())
            }
        }
        LazyColumn(state = list, modifier = Modifier.fillMaxWidth()) {
            items(sheet.rows, key = { it.chapterId }) { row ->
                val c = Ink.colors
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(if (row.isCurrent) c.wash else c.paper)
                        .combinedClickable(
                            onClick = { send(ReaderEvent.OpenChapterOf(row.chapterId)) },
                            onLongClick = { onAsk(row) },
                        ).padding(horizontal = InkSpace.Gutter, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        BasicText(
                            row.label,
                            style = InkText.title().copy(color = if (row.isRead && !row.isCurrent) c.muted else c.ink),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val facts =
                            listOfNotNull(
                                row.numberText.takeIf { it.isNotBlank() }?.let { "Ch. $it" },
                                row.scanlator,
                                row.lockedCountdown?.let { "Unlocks in $it" },
                            )
                        if (facts.isNotEmpty()) BasicText(facts.joinToString(" \u00B7 "), style = InkText.small(), maxLines = 1)
                    }
                    if (row.isCurrent) BasicText("Reading", style = InkText.kicker().copy(color = c.seal))
                }
            }
        }
    }
}

@Composable
private fun AskMarkRead(
    asking: ChapterSheetRow?,
    send: (ReaderEvent) -> Unit,
    onDone: () -> Unit,
) {
    asking?.let { row ->
        ReaderDialog(PaddingValues(), onDone) {
            BasicText("Mark chapters read?", style = InkText.heading(24))
            BasicText("Chapters up to \u201C${row.label}\u201D will be marked as read.", style = InkText.body())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InkButton("Cancel", onDone, Modifier.weight(1f), kind = InkButtonKind.Ghost)
                InkButton("Mark read", {
                    send(ReaderEvent.MarkReadUpTo(row.chapterId))
                    onDone()
                }, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PagesTab(
    sheet: ChapterSheetState,
    send: (ReaderEvent) -> Unit,
) {
    val view = sheet.pages ?: return
    Column(Modifier.fillMaxSize()) {
        PagesHeader(view, send)
        when (val pages = view.state) {
            ChapterPagesState.Loading -> {
                Note("Loading pages", null)
            }

            ChapterPagesState.Text -> {
                Note("This chapter is text", "Open it to read.") { send(ReaderEvent.OpenChapterOf(view.chapterId)) }
            }

            ChapterPagesState.Empty -> {
                Note("This chapter has no pages", "The source returned nothing to show yet.")
            }

            is ChapterPagesState.Locked -> {
                Note("Locked", null)
            }

            is ChapterPagesState.Failed -> {
                Note("Could not load the pages", "Check your connection, then try again.", "Retry") { send(ReaderEvent.SheetRetryPages) }
            }

            is ChapterPagesState.Ready -> {
                val sizes = PageThumbSize.entries
                val shapes = PageThumbAspect.entries
                Row(Modifier.padding(bottom = 6.dp)) {
                    InkPillTabs(
                        listOf("Small", "Medium", "Large"),
                        sizes.indexOf(sheet.thumbSize),
                        { send(ReaderEvent.SheetThumbSize(sizes[it])) },
                    )
                }
                InkPillTabs(
                    listOf("Tall", "Portrait", "Square"),
                    shapes.indexOf(sheet.thumbAspect),
                    { send(ReaderEvent.SheetThumbAspect(shapes[it])) },
                )
                LazyVerticalGrid(
                    GridCells.Adaptive(
                        sheet.thumbSize.maxTileWidth
                            .toFloat()
                            .dp * MIN_TILE_SHARE,
                    ),
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(InkSpace.Gutter),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    itemsIndexed(pages.pages) { index, ref ->
                        val c = Ink.colors
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            RemoteImage(
                                ref,
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(sheet.thumbAspect.ratio.toFloat())
                                    .clip(InkShapes.Tile)
                                    .border(
                                        if (index ==
                                            pages.currentPage
                                        ) {
                                            2.dp
                                        } else {
                                            1.dp
                                        },
                                        if (index ==
                                            pages.currentPage
                                        ) {
                                            c.seal
                                        } else {
                                            c.hairline
                                        },
                                        InkShapes.Tile,
                                    ).clickable { send(ReaderEvent.OpenChapterOf(view.chapterId, index)) },
                            )
                            BasicText("${index + 1}", Modifier.padding(top = 4.dp), style = InkText.small())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PagesHeader(
    view: ChapterPagesView,
    send: (ReaderEvent) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (view.previousId != null) InkIconButton(InkIcons.Back, "Previous chapter", { send(ReaderEvent.SheetStepPages(false)) })
        Column(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText(view.label, style = InkText.title(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText("${view.position} of ${view.count}", style = InkText.small())
        }
        if (view.nextId != null) InkIconButton(InkIcons.Forward, "Next chapter", { send(ReaderEvent.SheetStepPages(true)) })
    }
}

@Composable
private fun Note(
    title: String,
    body: String?,
    action: String = "Open chapter",
    onAction: (() -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        BasicText(title, style = InkText.title())
        body?.let { BasicText(it, style = InkText.small()) }
        if (onAction != null) InkButton(action, onAction, Modifier.padding(top = 14.dp), kind = InkButtonKind.Ghost)
    }
}

private const val MIN_TILE_SHARE = 0.8f
