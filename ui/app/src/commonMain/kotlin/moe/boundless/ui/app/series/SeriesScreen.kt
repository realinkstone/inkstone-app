@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package moe.boundless.ui.app.series

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SourceMedium
import moe.boundless.feature.series.ChapterRow
import moe.boundless.feature.series.ChapterSort
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.SeriesUiState
import moe.boundless.feature.series.copies.ChapterScope
import moe.boundless.feature.series.copies.SeriesCopiesEvent
import moe.boundless.feature.series.sources.SourcesEvent
import moe.boundless.feature.tracking.screen.TrackCardEvent
import moe.boundless.ui.app.CoverStage
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.back
import moe.boundless.ui.app.resources.series_add
import moe.boundless.ui.app.resources.series_author
import moe.boundless.ui.app.resources.series_blocked
import moe.boundless.ui.app.resources.series_cancelled
import moe.boundless.ui.app.resources.series_chapter_count
import moe.boundless.ui.app.resources.series_chapters
import moe.boundless.ui.app.resources.series_comic
import moe.boundless.ui.app.resources.series_comments
import moe.boundless.ui.app.resources.series_completed
import moe.boundless.ui.app.resources.series_continue
import moe.boundless.ui.app.resources.series_failed
import moe.boundless.ui.app.resources.series_genres
import moe.boundless.ui.app.resources.series_hiatus
import moe.boundless.ui.app.resources.series_in_library
import moe.boundless.ui.app.resources.series_info
import moe.boundless.ui.app.resources.series_locked
import moe.boundless.ui.app.resources.series_more
import moe.boundless.ui.app.resources.series_newest
import moe.boundless.ui.app.resources.series_no_chapters
import moe.boundless.ui.app.resources.series_novel
import moe.boundless.ui.app.resources.series_oldest
import moe.boundless.ui.app.resources.series_ongoing
import moe.boundless.ui.app.resources.series_publisher
import moe.boundless.ui.app.resources.series_read
import moe.boundless.ui.app.resources.series_retry
import moe.boundless.ui.app.resources.series_score
import moe.boundless.ui.app.resources.series_show_less
import moe.boundless.ui.app.resources.series_show_more
import moe.boundless.ui.app.resources.series_source
import moe.boundless.ui.app.resources.series_start
import moe.boundless.ui.app.resources.series_time_left
import moe.boundless.ui.app.resources.series_unavailable
import moe.boundless.ui.app.resources.sources_finding
import moe.boundless.ui.app.stats.LocalCoverImage
import moe.boundless.ui.mint.AccentDot
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintDesktop
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintMotion
import moe.boundless.ui.mint.MintStatusBand
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintTopBar
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.MonoTabs
import moe.boundless.ui.mint.mintCaps
import moe.boundless.ui.mint.mintCoverDisc
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Test tags of the Mint title page. */
public object SeriesTags {
    public const val LIST: String = "mint-series-list"
    public const val CONTINUE: String = "mint-series-continue"
    public const val LIBRARY: String = "mint-series-library"
    public const val CHAPTER: String = "mint-series-chapter"
    public const val MORE: String = "mint-series-more"

    /** The chapters' own list, in the two pane layout of a wide window. */
    public const val CHAPTER_LIST: String = "mint-series-chapter-list"
}

private enum class Pane { Info, Chapters, Comments }

/** From this width the page is two panes: details on the left, chapters on the right. */
private val WIDE = 1000.dp

/** The desktop page: room at the sides, between the panes, and the widest each pane gets. */
private val DESKTOP_SIDE = 30.dp
private val DESKTOP_GAP = 40.dp
private val DESKTOP_DETAILS_MAX = 660.dp
private val DESKTOP_CHAPTERS_MAX = 960.dp

/** How far below the bar the details start on a wide window, the room the cover banner shows in. */
private val BANNER = 230.dp

/**
 * The title page in the Mint look, the same on every platform. [host] holds what each platform does its own way (comments, tracking,
 * categories, the cover picker, other sources, migrate, website, copy link), and [chapterDate] writes a chapter's date in the reader's
 * locale.
 */
@Composable
public fun SeriesScreen(
    state: SeriesUiState,
    onEvent: (SeriesEvent) -> Unit,
    onBack: (() -> Unit)?,
    host: SeriesHostActions,
    chapterDate: (Long?) -> String?,
    modifier: Modifier = Modifier,
    extras: SeriesExtras = SeriesExtras(),
    contentPadding: PaddingValues = PaddingValues(),
    listState: LazyListState = rememberLazyListState(),
    memory: SeriesPageMemory? = null,
) {
    Box(modifier.fillMaxSize().background(MintColors.Page), contentAlignment = Alignment.TopCenter) {
        val header = state.header
        if (header == null || state.phase == SeriesPhase.Blocked || state.phase == SeriesPhase.SourceUnavailable) {
            if (state.phase != SeriesPhase.Loading) Notice(state.phase, contentPadding, onBack, onEvent)
            MintStatusBand(contentPadding.calculateTopPadding())
        } else {
            Page(state, header, onEvent, onBack, host, extras, chapterDate, contentPadding, memory?.list ?: listState, memory)
        }
    }
}

@Composable
private fun Page(
    state: SeriesUiState,
    header: SeriesHeader,
    onEvent: (SeriesEvent) -> Unit,
    onBack: (() -> Unit)?,
    host: SeriesHostActions,
    extras: SeriesExtras,
    chapterDate: (Long?) -> String?,
    padding: PaddingValues,
    listState: LazyListState,
    memory: SeriesPageMemory?,
) {
    val saved = rememberSaveable { mutableIntStateOf(state.openPane?.coerceIn(0, 1) ?: 0) }
    // A host that lets the page go while the reader is open keeps the tab in [memory], so Back lands where one left.
    val held = memory?.pane
    if (held != null && held.intValue < 0) held.intValue = state.openPane?.coerceIn(0, 1) ?: 0
    var pane by (held ?: saved)
    val onOpenComments = host.onOpenComments
    val panes = if (onOpenComments != null) Pane.entries else listOf(Pane.Info, Pane.Chapters)
    val labels =
        mapOf(
            Pane.Info to stringResource(Res.string.series_info),
            Pane.Chapters to stringResource(Res.string.series_chapters),
            Pane.Comments to stringResource(Res.string.series_comments),
        )
    val chapterPage = remember { ChapterPageState(state.filters.query) }
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var markAll by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val onMore = { menuOpen = true }
    val pastCover by remember(listState) { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    val band by animateFloatAsState(if (pastCover) 1f else 0f, tween(MintMotion.PRESS_MS))
    val selectPane: (Pane) -> Unit = { picked ->
        if (picked == Pane.Comments) {
            onOpenComments?.invoke()
        } else {
            pane = picked.ordinal
            onEvent(SeriesEvent.PaneShown(picked.ordinal))
        }
    }
    val chapters: LazyListScope.() -> Unit = { chapterItems(state, extras, chapterPage, chapterDate, onEvent) }
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val wide = maxWidth >= WIDE
        val desktop = LocalMintDesktop.current
        // The desktop window is used edge to edge: details on the left up to a width, chapters beside them up to another.
        val details = ((maxWidth - DESKTOP_SIDE * 2 - DESKTOP_GAP) * 0.44f).coerceAtMost(DESKTOP_DETAILS_MAX)
        val chaptersWidth = (maxWidth - DESKTOP_SIDE * 2 - DESKTOP_GAP - details).coerceAtMost(DESKTOP_CHAPTERS_MAX)
        if (wide) {
            // A wide window: the cover is the backdrop of the whole window, the details on the left and the chapters on the right,
            // each scrolling alone under one bar.
            val chapterList = memory?.chapters ?: rememberLazyListState()
            WideBackdrop(header, padding.calculateTopPadding())
            Row(
                Modifier
                    .fillMaxSize()
                    .then(if (desktop) Modifier.padding(horizontal = DESKTOP_SIDE) else Modifier.widthIn(max = 1280.dp))
                    .padding(top = padding.calculateTopPadding() + MintMetrics.BarHeight),
                horizontalArrangement = Arrangement.spacedBy(if (desktop) DESKTOP_GAP else 24.dp),
            ) {
                LazyColumn(
                    (if (desktop) Modifier.width(details) else Modifier.weight(0.44f)).fillMaxHeight().testTag(SeriesTags.LIST),
                    state = listState,
                    contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + 32.dp),
                ) {
                    item("hero") { Heading(header, state.chapters.total, Modifier.padding(top = BANNER)) }
                    item("actions") { Actions(state, onEvent) }
                    item("info") { Info(state, header, onEvent, extras, host.onOpenTracking) }
                }
                LazyColumn(
                    (
                        if (desktop) {
                            Modifier.width(
                                chaptersWidth,
                            )
                        } else {
                            Modifier.weight(0.56f)
                        }
                    ).fillMaxHeight().testTag(SeriesTags.CHAPTER_LIST),
                    state = chapterList,
                    contentPadding = PaddingValues(top = BANNER + 8.dp, bottom = padding.calculateBottomPadding() + 32.dp),
                ) {
                    item("chapters-head") {
                        Gutter {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                MonoLabel(labels.getValue(Pane.Chapters), Modifier.weight(1f), color = MintColors.Bone)
                                if (onOpenComments != null) {
                                    MintTextAction(labels.getValue(Pane.Comments), onOpenComments, Modifier.offset(x = 6.dp))
                                }
                            }
                        }
                    }
                    chapters()
                }
            }
            Box(Modifier.fillMaxWidth().padding(top = padding.calculateTopPadding())) { TopBar(onBack, onMore, overCover = true) }
        } else {
            LazyColumn(
                Modifier.widthIn(max = 720.dp).fillMaxWidth().testTag(SeriesTags.LIST),
                state = listState,
                contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + 32.dp),
            ) {
                item("hero") { Hero(header, state.chapters.total, padding.calculateTopPadding(), onBack, onMore) }
                item("actions") { Actions(state, onEvent) }
                item("tabs") {
                    Gutter(Modifier.padding(top = 28.dp)) {
                        MonoTabs(panes, panes[pane.coerceAtMost(panes.lastIndex)], { labels.getValue(it) }, selectPane)
                    }
                }
                if (pane == Pane.Info.ordinal) {
                    item("info") { Info(state, header, onEvent, extras, host.onOpenTracking) }
                } else {
                    chapters()
                }
            }
        }
        MintStatusBand(padding.calculateTopPadding(), Modifier.graphicsLayer { alpha = band })
        if (chapterPage.picking) {
            PickBar(
                state,
                chapterPage,
                onEvent,
                Modifier.align(Alignment.BottomCenter).widthIn(max = 720.dp).padding(bottom = padding.calculateBottomPadding()),
            )
        }
        SeriesQuestions(state, onEvent)
        if (menuOpen) SeriesMenuSheet(state, host, onEvent, { editing = true }, { markAll = it }) { menuOpen = false }
        markAll?.let { read -> MarkAllDialog(read, state.chapters.total, onEvent) { markAll = null } }
        // One notice at a time, the page's own first, then tracking's and the sources'.
        val track = extras.track?.message
        val sources = extras.sources?.message
        val notice = state.message ?: track ?: sources
        MintToast(
            notice?.id,
            notice?.text,
            {
                when (notice) {
                    null -> Unit
                    state.message -> onEvent(SeriesEvent.MessageShown(notice.id))
                    track -> extras.onTrack(TrackCardEvent.MessageShown(notice.id))
                    else -> extras.onSources(SourcesEvent.MessageShown(notice.id))
                }
            },
            Modifier.align(Alignment.BottomCenter).padding(bottom = padding.calculateBottomPadding()),
            isError = notice?.isError == true,
        )
        state.details?.takeIf { editing }?.let { EditDetailsDialog(it, onEvent) { editing = false } }
    }
}

/** The chapters part: the all-sources switch, the tools, and the rows (or the merged rows, or the volumes). */
private fun LazyListScope.chapterItems(
    state: SeriesUiState,
    extras: SeriesExtras,
    chapterPage: ChapterPageState,
    chapterDate: (Long?) -> String?,
    onEvent: (SeriesEvent) -> Unit,
) {
    val copies = extras.copies?.takeIf { it.canMerge }
    if (copies != null) item("scope") { Gutter(Modifier.padding(top = 18.dp)) { ScopeTabs(copies, extras.onCopies) } }
    val merged = copies?.takeIf { it.scope == ChapterScope.AllSources }
    if (merged != null) {
        items(merged.rows, key = { "m-" + it.id }) { row ->
            MergedLine(row, chapterDate(row.timeEpochMillis)) { extras.onCopies(SeriesCopiesEvent.OpenRow(row)) }
        }
        if (merged.loadingLists > 0) {
            item("merging") { Gutter(Modifier.padding(top = 16.dp)) { MonoLabel(stringResource(Res.string.sources_finding)) } }
        }
        return
    }
    item("tools") { ChapterTools(state, chapterPage, onEvent) }
    val volumes = state.volumes?.takeIf { it.isShowing }
    val rows = volumes?.rows ?: state.chapters.rows
    if (volumes?.failed == true) item("volumes-failed") { VolumesFailed(onEvent) }
    if (rows.isEmpty() && !state.chapters.isLoading && volumes?.isLoading != true) {
        item("none") { Gutter(Modifier.padding(top = 24.dp)) { MonoLabel(stringResource(Res.string.series_no_chapters)) } }
    }
    items(rows, key = { "c-" + it.id }) { row ->
        ChapterLine(
            row,
            chapterDate(row.timeEpochMillis),
            picked = row.id in chapterPage.picked,
            picking = chapterPage.picking && volumes == null,
            onOpen = { onEvent(if (volumes != null) SeriesEvent.OpenVolume(row.id) else SeriesEvent.OpenChapter(row.id)) },
            onPick = { if (volumes == null) chapterPage.toggle(row.id) },
        )
    }
}

/** The cover behind a wide window: as wide as the window, cropped, fading to the page well before the chapters run under it. */
@Composable
private fun WideBackdrop(
    header: SeriesHeader,
    statusBar: Dp,
) {
    if (header.cover == null || header.coverBlurred) return
    val cover = LocalCoverImage.current
    // A banner: the picture shows above the details and is black by the time the title starts, so its own lettering never meets ours.
    Box(Modifier.fillMaxWidth().height(statusBar + MintMetrics.BarHeight + BANNER + 40.dp)) {
        CoverStage(header.cover, blurred = false, modifier = Modifier.fillMaxSize(), glowOnly = true) { cover(header.cover, it) }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to MintColors.Page.copy(alpha = 0.7f),
                    0.2f to MintColors.Page.copy(alpha = 0.2f),
                    0.5f to MintColors.Page.copy(alpha = 0.3f),
                    0.78f to MintColors.Page.copy(alpha = 0.92f),
                    1f to MintColors.Page,
                ),
            ),
        )
    }
}

@Composable
private fun TopBar(
    onBack: (() -> Unit)?,
    onMore: (() -> Unit)?,
    overCover: Boolean = false,
) {
    MintTopBar("", onBack = onBack, backLabel = stringResource(Res.string.back), overCover = overCover) {
        Spacer(Modifier.weight(1f))
        if (onMore != null) {
            val more = stringResource(Res.string.series_more)
            Box(
                Modifier
                    .heightIn(min = 44.dp)
                    .widthIn(min = 44.dp)
                    .then(if (overCover) Modifier.mintCoverDisc() else Modifier)
                    .semantics { contentDescription = more }
                    .clickable(role = Role.Button, onClick = onMore)
                    .testTag(SeriesTags.MORE),
                contentAlignment = Alignment.Center,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(3) {
                        Box(
                            Modifier
                                .width(4.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(MintColors.Bone),
                        )
                    }
                }
            }
        }
    }
}

/**
 * The top of the page: the cover fills the width behind the bar and the title, cropped, and fades into the page so the title sits on
 * it. No blur and no frame. A cover the content rules blur is left out, so the page starts on plain black.
 */
@Composable
private fun Hero(
    header: SeriesHeader,
    chapterTotal: Int,
    statusBar: Dp,
    onBack: (() -> Unit)?,
    onMore: (() -> Unit)?,
) {
    val cover = LocalCoverImage.current
    val showCover = header.cover != null && !header.coverBlurred
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // The cover shows for about the top half of a phone, and stops short of filling a wide window.
        val drop = if (showCover) (maxWidth * 0.58f).coerceAtMost(340.dp) else 24.dp
        if (showCover) {
            // The picture ends where the title starts and is black by then, so the title never sits on a cover's own lettering.
            Box(Modifier.fillMaxWidth().height(statusBar + MintMetrics.BarHeight + drop + 24.dp)) {
                // Cropped around the face.
                CoverStage(
                    header.cover,
                    blurred = false,
                    modifier = Modifier.fillMaxSize(),
                ) { cover(header.cover, it) }
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            // Dark enough at the top that the bar reads on the brightest cover.
                            0f to MintColors.Page.copy(alpha = 0.8f),
                            0.2f to MintColors.Page.copy(alpha = 0.45f),
                            0.34f to MintColors.Page.copy(alpha = 0.05f),
                            0.62f to MintColors.Page.copy(alpha = 0.25f),
                            0.86f to MintColors.Page.copy(alpha = 0.88f),
                            1f to MintColors.Page,
                        ),
                    ),
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(top = statusBar)) {
            TopBar(onBack, onMore, overCover = showCover)
            Heading(header, chapterTotal, Modifier.padding(top = drop))
        }
    }
}

/** Status, count and kind in mono, the title in display capitals, and who made it and where it is from. */
@Composable
private fun Heading(
    header: SeriesHeader,
    chapterTotal: Int,
    modifier: Modifier = Modifier,
) {
    val fonts = LocalMintFonts.current
    Column(
        modifier.fillMaxWidth().padding(horizontal = MintMetrics.Gutter),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (header.status == MangaStatus.Ongoing) AccentDot()
            val bits =
                listOfNotNull(
                    statusText(header.status),
                    if (chapterTotal >
                        0
                    ) {
                        pluralStringResource(Res.plurals.series_chapter_count, chapterTotal, chapterTotal)
                    } else {
                        null
                    },
                    mediumText(header.medium),
                )
            MonoLabel(bits.joinToString(" / "), color = MintColors.Bone)
        }
        BasicText(
            header.title.uppercase(),
            Modifier.fillMaxWidth(),
            style = MintType.display(fonts).copy(fontSize = titleSize(header.title), lineHeight = titleSize(header.title)),
            maxLines = 5,
            overflow = TextOverflow.Ellipsis,
        )
        val byline = listOfNotNull(header.author?.takeIf { it.isNotBlank() }, header.sourceName).joinToString(" / ")
        BasicText(byline, style = MintType.body(fonts), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Short titles set large, long ones smaller, so a title never runs to more than four lines on a phone. */
private fun titleSize(title: String) =
    when {
        title.length <= 18 -> 42.sp
        title.length <= 40 -> 34.sp
        else -> 28.sp
    }

@Composable
private fun Actions(
    state: SeriesUiState,
    onEvent: (SeriesEvent) -> Unit,
) {
    Gutter(Modifier.padding(top = 24.dp)) {
        val resume = state.resume
        // Where Continue goes, said once above the button: the chapter and how far in.
        resume?.takeIf { it.isContinue }?.let {
            val percent = (it.progressFraction * 100).toInt()
            val where = if (percent in 1..99) "${it.chapterTitle} / $percent%" else it.chapterTitle
            MonoLabel(where, Modifier.padding(bottom = 12.dp), maxLines = 1)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (resume != null) {
                val word = stringResource(if (resume.isContinue) Res.string.series_continue else Res.string.series_start)
                MintButton(word, { onEvent(SeriesEvent.Resume) }, Modifier.testTag(SeriesTags.CONTINUE))
            }
            LibraryButton(state.library.inLibrary, !state.library.isBusy) { onEvent(SeriesEvent.ToggleLibrary) }
        }
    }
}

/** Save or remove the title: a round hairline button with a bookmark, filled in the accent while the title is saved. */
@Composable
private fun LibraryButton(
    saved: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val accent = LocalMintAccent.current
    val label = stringResource(if (saved) Res.string.series_in_library else Res.string.series_add)
    val fill by animateColorAsState(if (saved) accent else Color.Transparent, tween(300))
    Box(
        Modifier
            .size(MintMetrics.ButtonHeight)
            .clip(CircleShape)
            .background(fill)
            .border(MintMetrics.Hairline, if (saved) accent else MintColors.Bone, CircleShape)
            .semantics {
                contentDescription = label
                selected = saved
            }.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .testTag(SeriesTags.LIBRARY),
        contentAlignment = Alignment.Center,
    ) {
        val ink = if (saved) MintColors.Ink else MintColors.Bone
        Canvas(Modifier.size(width = 14.dp, height = 18.dp)) {
            val mark =
                Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width, size.height)
                    lineTo(size.width / 2, size.height * 0.72f)
                    lineTo(0f, size.height)
                    close()
                }
            if (saved) drawPath(mark, ink) else drawPath(mark, ink, style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
        }
    }
}

@Composable
private fun Info(
    state: SeriesUiState,
    header: SeriesHeader,
    onEvent: (SeriesEvent) -> Unit,
    extras: SeriesExtras,
    onSetUpTracking: (() -> Unit)?,
) {
    val fonts = LocalMintFonts.current
    Gutter(Modifier.padding(top = 22.dp)) {
        header.synopsis?.takeIf { it.isNotBlank() }?.let { synopsis ->
            var cut by remember(synopsis) { mutableStateOf(false) }
            BasicText(
                synopsis,
                style = MintType.body(fonts),
                maxLines = if (state.synopsisExpanded) Int.MAX_VALUE else 5,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!state.synopsisExpanded) cut = it.hasVisualOverflow },
            )
            if (cut || state.synopsisExpanded) {
                val toggle = stringResource(if (state.synopsisExpanded) Res.string.series_show_less else Res.string.series_show_more)
                Box(
                    Modifier.heightIn(min = 44.dp).clickable(role = Role.Button) { onEvent(SeriesEvent.ToggleSynopsis) },
                    contentAlignment = Alignment.CenterStart,
                ) { MonoLabel(toggle, color = MintColors.Bone) }
            } else {
                Spacer(Modifier.height(16.dp))
            }
        }
        if (header.tags.isNotEmpty()) {
            Field(stringResource(Res.string.series_genres)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    header.tags.forEach { MonoLabel(it, color = MintColors.Bone) }
                }
            }
        }
        state.timeLeft?.let { Field(stringResource(Res.string.series_time_left)) { Value(it) } }
        // The databases' scores below say it better than the source's one figure.
        header.communityRating
            ?.takeIf {
                it > 0.0 &&
                    extras.about
                        ?.sections
                        ?.scores
                        .isNullOrEmpty()
            }?.let { score ->
                Field(stringResource(Res.string.series_score)) { Value(((score * 10).toInt() / 10.0).toString()) }
            }
        header.author?.takeIf { it.isNotBlank() }?.let { Field(stringResource(Res.string.series_author)) { Value(it) } }
        header.publisher?.takeIf { it.isNotBlank() }?.let { Field(stringResource(Res.string.series_publisher)) { Value(it) } }
        Field(stringResource(Res.string.series_source)) { Value(header.sourceName) }
        extras.friends?.let { FriendsReading(it) }
        extras.track?.let { TrackingSection(it, header.title, extras.onTrack, onSetUpTracking) }
        SourcesSection(extras.sources, extras.onSources, extras.copies, extras.onCopies, header.title)
        extras.about?.let { AboutSections(it, extras.onAbout) }
        Hairline()
    }
}

@Composable
internal fun Field(
    label: String,
    content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        Hairline()
        Column(Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MonoLabel(label)
            content()
        }
    }
}

@Composable
private fun Value(text: String) {
    BasicText(text, style = MintType.title(LocalMintFonts.current))
}

@Composable
private fun Notice(
    phase: SeriesPhase,
    padding: PaddingValues,
    onBack: (() -> Unit)?,
    onEvent: (SeriesEvent) -> Unit,
) {
    val fonts = LocalMintFonts.current
    Column(Modifier.widthIn(max = 720.dp).fillMaxSize().padding(padding)) {
        MintTopBar("", onBack = onBack, backLabel = stringResource(Res.string.back))
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = MintMetrics.Gutter),
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        ) {
            val words =
                when (phase) {
                    SeriesPhase.Blocked -> Res.string.series_blocked
                    SeriesPhase.SourceUnavailable -> Res.string.series_unavailable
                    else -> Res.string.series_failed
                }
            BasicText(stringResource(words), style = MintType.title(fonts).copy(fontSize = 20.sp, lineHeight = 26.sp))
            if (phase == SeriesPhase.Failed) MintButton(stringResource(Res.string.series_retry), { onEvent(SeriesEvent.Retry) })
        }
    }
}

@Composable
internal fun Gutter(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxWidth().padding(horizontal = MintMetrics.Gutter)) { content() }
}

@Composable
private fun statusText(status: MangaStatus): String? =
    when (status) {
        MangaStatus.Ongoing -> stringResource(Res.string.series_ongoing)
        MangaStatus.Completed -> stringResource(Res.string.series_completed)
        MangaStatus.Hiatus -> stringResource(Res.string.series_hiatus)
        MangaStatus.Cancelled -> stringResource(Res.string.series_cancelled)
        MangaStatus.Unknown -> null
    }

@Composable
private fun mediumText(medium: SourceMedium): String =
    stringResource(if (medium == SourceMedium.Novel) Res.string.series_novel else Res.string.series_comic)

private val MintCoverShape =
    androidx.compose.foundation.shape
        .RoundedCornerShape(4.dp)

/**
 * What the page keeps of itself for a host that drops it while another page is open (the desktop, while the reader is up): the tab
 * and the scroll. Keep one per title for as long as the title is in the back stack.
 */
@Stable
public class SeriesPageMemory {
    public val list: LazyListState = LazyListState()
    public val chapters: LazyListState = LazyListState()
    internal val pane: MutableIntState = mutableIntStateOf(-1)
}
