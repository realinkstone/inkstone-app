package app.inkstone.ui.app.pages

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkstone.ui.app.InkImage
import app.inkstone.ui.app.InkNavigator
import app.inkstone.ui.app.InkPage
import app.inkstone.ui.app.NavEffect
import app.inkstone.ui.app.SeriesPeek
import app.inkstone.ui.app.SeriesPeeks
import app.inkstone.ui.app.sharedCover
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkEmpty
import app.inkstone.ui.ink.InkIcon
import app.inkstone.ui.ink.InkIconButton
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkKicker
import app.inkstone.ui.ink.InkMotion
import app.inkstone.ui.ink.InkRule
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkTabItem
import app.inkstone.ui.ink.InkTabs
import app.inkstone.ui.ink.InkText
import app.inkstone.ui.ink.inkClickable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.feature.series.ChapterDownload
import moe.boundless.feature.series.ChapterRow
import moe.boundless.feature.series.ResumeAction
import moe.boundless.feature.series.SeriesDestination
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.SeriesUiState
import moe.boundless.feature.series.SeriesViewModel
import moe.boundless.feature.series.metadata.MetadataEvent
import moe.boundless.feature.series.metadata.MetadataUiState
import moe.boundless.feature.series.metadata.MetadataViewModel
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.math.abs
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

@Composable
internal fun SeriesPage(
    series: SeriesRef,
    nav: InkNavigator,
) {
    val vm = koinViewModel<SeriesViewModel>(key = series.toString(), parameters = { parametersOf(series) })
    val state by vm.state.collectAsState()
    NavEffect(state.navRequest, { vm.onEvent(SeriesEvent.NavHandled(it)) }) { d ->
        when (d) {
            is SeriesDestination.OpenChapter -> nav.push(InkPage.Reader(d.chapter))
        }
    }
    // What the public databases know, looked up by the title's name once it is known. Video titles are not looked up: the
    // databases here hold comics and novels.
    val title = state.header?.title
    val medium = state.header?.medium
    val meta = koinViewModel<MetadataViewModel>(key = "metadata_${series.sourceId}_$title")
    val about by meta.state.collectAsState()
    LaunchedEffect(title, medium) {
        if (!title.isNullOrBlank() && medium != null && medium != SourceMedium.Video) {
            meta.onEvent(MetadataEvent.Load(listOf(title), novel = medium == SourceMedium.Novel))
        }
    }
    Box(Modifier.fillMaxSize()) {
        SeriesBody(series, state, vm::onEvent, nav, about, meta::onEvent)
        SeriesQuestions(state, vm::onEvent, Modifier.align(Alignment.BottomCenter))
    }
}

/**
 * What the page asks or tells over itself: a notice at the foot ("Linked to MangaDex.", a refresh that failed), "Which chapter?"
 * when Continue cannot name one, and "Already in your library" when Add finds the title saved from another source.
 */
@Composable
internal fun SeriesQuestions(
    state: SeriesUiState,
    onEvent: (SeriesEvent) -> Unit,
    noteModifier: Modifier = Modifier,
) {
    PageNote(state.message, noteModifier) { onEvent(SeriesEvent.MessageShown(it)) }
    ChapterQuestion(state.chapterChoices, { onEvent(SeriesEvent.ChooseChapter(it)) }, { onEvent(SeriesEvent.DismissChapterChoices) })
    DuplicateQuestion(state.duplicate) { onEvent(SeriesEvent.ResolveDuplicate(it)) }
}

// The parts under the header. Swiping across the page moves between them. Volumes is there only when the source lists them.
private enum class SeriesTab { Chapters, Volumes, About }

/** The title page drawn from its state. [top] is the status bar the page runs under. */
@Suppress("DEPRECATION")
@Composable
internal fun SeriesBody(
    series: SeriesRef,
    state: SeriesUiState,
    onEvent: (SeriesEvent) -> Unit,
    nav: InkNavigator,
    about: MetadataUiState,
    onAbout: (MetadataEvent) -> Unit,
    top: Dp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
) {
    val c = Ink.colors
    val header = state.header
    // What the tapped card showed, so the page has a cover and a title before the source answers.
    val peek = remember(series) { SeriesPeeks[series] }
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(COPIED_MS)
            copied = false
        }
    }
    val list = rememberLazyListState()
    var trailer by remember(series) { mutableStateOf<String?>(null) }
    var photo by remember(series) { mutableStateOf<Int?>(null) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // A wide window keeps the page to a readable column in the middle; the backdrop still spans it.
        val side = ((maxWidth - MAX_WIDTH) / 2).coerceAtLeast(0.dp)
        val wide = maxWidth >= WIDE
        // The source's wide banner, else the cover, blurred and faint, behind the top of the page and the status bar. It drifts up
        // slower than the page and fades as the header leaves, so nothing jumps when the header scrolls out.
        val backdrop = if (header != null) (header.banner ?: header.cover).takeIf { !header.coverBlurred } else peek?.cover
        if (backdrop != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(BACKDROP_HEIGHT + top)
                    .graphicsLayer {
                        val hero =
                            list.layoutInfo.visibleItemsInfo
                                .firstOrNull()
                                ?.takeIf { it.index == 0 }
                        val scrolled = list.firstVisibleItemScrollOffset.toFloat()
                        alpha = if (hero == null) 0f else BACKDROP_ALPHA * (1f - scrolled / hero.size.coerceAtLeast(1)).coerceIn(0f, 1f)
                        translationY = -scrolled * PARALLAX
                    },
            ) {
                InkImage(backdrop, Modifier.fillMaxSize(), blurred = true)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to c.paper.copy(alpha = 0.15f), 1f to c.paper)))
            }
        }
        SeriesList(
            series = series,
            state = state,
            onEvent = onEvent,
            nav = nav,
            list = list,
            top = top,
            side = side,
            wide = wide,
            width = maxWidth - side * 2,
            peek = peek,
            copied = copied,
            about = about,
            onAbout = onAbout,
            onTrailer = { trailer = it },
            onPhoto = { photo = it },
        ) { title ->
            clipboard.setText(AnnotatedString(title))
            copied = true
        }
        if (header != null) {
            trailer?.let { TrailerPlayer(it, header.title) { trailer = null } }
            photo?.let { PhotoViewer(header, it) { photo = null } }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalTime::class)
@Composable
private fun SeriesList(
    series: SeriesRef,
    state: SeriesUiState,
    onEvent: (SeriesEvent) -> Unit,
    nav: InkNavigator,
    list: LazyListState,
    top: Dp,
    side: Dp,
    wide: Boolean,
    width: Dp,
    peek: SeriesPeek?,
    copied: Boolean,
    about: MetadataUiState,
    onAbout: (MetadataEvent) -> Unit,
    onTrailer: (String) -> Unit,
    onPhoto: (Int) -> Unit,
    copy: (String) -> Unit,
) {
    val c = Ink.colors
    val header = state.header
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var picked by rememberSaveable(series) { mutableStateOf(SeriesTab.Chapters) }
    // The season the episode list shows. Until one is picked it is the season being watched, else the first.
    var seasonPicked by rememberSaveable(series) { mutableStateOf<String?>(null) }
    val seasons = state.chapters.seasons
    val season =
        if (seasons.isEmpty()) {
            null
        } else {
            seasonPicked?.takeIf { id -> seasons.any { it.id == id } }
                ?: state.chapters.rows
                    .firstOrNull { it.isResume }
                    ?.season
                ?: seasons.first().id
        }
    val hasVolumes = state.volumes != null
    val tabs = listOfNotNull(SeriesTab.Chapters, SeriesTab.Volumes.takeIf { hasVolumes }, SeriesTab.About)
    val tab = picked.takeIf { it in tabs } ?: SeriesTab.Chapters
    val at = tabs.indexOf(tab)
    // The volume list loads the first time its tab opens.
    LaunchedEffect(tab, hasVolumes) { if (hasVolumes) onEvent(SeriesEvent.SetShowVolumes(tab == SeriesTab.Volumes)) }
    val now = remember { Clock.System.now().toEpochMilliseconds() }
    val video = header?.medium == SourceMedium.Video
    // A video title with a single episode is a film: it gets one Watch button and no episode list, so no tabs either.
    val movie = video && !state.chapters.isLoading && state.chapters.total == 1
    val opening = header == null && state.phase !in listOf(SeriesPhase.Failed, SeriesPhase.Blocked, SeriesPhase.SourceUnavailable)
    // The half under the tabs follows a sideways drag a little, then slides in from the side it was pushed to.
    val drift = remember { Animatable(0f) }
    val choose: (SeriesTab) -> Unit = { next ->
        if (next != tab && header != null) {
            val from = if (tabs.indexOf(next) > at) 1f else -1f
            picked = next
            scope.launch {
                if (list.firstVisibleItemIndex > TABS_AT) list.scrollToItem(TABS_AT)
                drift.snapTo(from * with(density) { DRIFT_IN.toPx() })
                drift.animateTo(0f, InkMotion.standard(InkMotion.LONG))
            }
        }
    }
    // How far the tabs sit below the status bar's edge: they stop under it instead of sliding beneath the clock.
    val push: () -> Float = {
        val topPx = with(density) { top.toPx() }
        val hero =
            list.layoutInfo.visibleItemsInfo
                .firstOrNull()
                ?.takeIf { it.index == 0 }
        val natural = if (hero != null) (hero.offset + hero.size).toFloat() else Float.NEGATIVE_INFINITY
        (topPx - natural).coerceIn(0f, topPx)
    }
    val swipe =
        Modifier.pointerInput(tab, tabs.size, movie, header != null, top) {
            if (movie || header == null) return@pointerInput
            var travelled = 0f
            var live = false
            detectHorizontalDragGestures(
                onDragStart = { at ->
                    // Only the half under the tabs swipes, and never from the left edge, where iOS goes back.
                    val seen = list.layoutInfo.visibleItemsInfo
                    val heroEnd = seen.firstOrNull()?.takeIf { it.index == 0 }?.let { it.offset + it.size } ?: 0
                    val tabs = seen.firstOrNull { it.key == "tabs" }?.size ?: 0
                    // The tabs sit under the header, or stuck under the status bar once it has gone.
                    val tabsEnd = maxOf(heroEnd.toFloat(), top.toPx()) + tabs
                    live = at.x > EDGE.toPx() && at.y > tabsEnd
                    travelled = 0f
                },
                onHorizontalDrag = { change, amount ->
                    if (live) {
                        change.consume()
                        travelled += amount
                        val open = (travelled < 0 && at < tabs.lastIndex) || (travelled > 0 && at > 0)
                        scope.launch { drift.snapTo(travelled * if (open) FOLLOW else FOLLOW / 3) }
                    }
                },
                onDragEnd = {
                    val far = SWIPE.toPx()
                    when {
                        !live -> {}

                        travelled < -far && at < tabs.lastIndex -> {
                            choose(tabs[at + 1])
                        }

                        travelled > far && at > 0 -> {
                            choose(tabs[at - 1])
                        }

                        else -> {
                            scope.launch { drift.animateTo(0f, InkMotion.standard()) }
                        }
                    }
                },
                onDragCancel = { scope.launch { drift.animateTo(0f, InkMotion.standard()) } },
            )
        }
    // Each row of the half under the tabs moves with the drag; only the drawing reads it.
    val drifting =
        Modifier.graphicsLayer {
            translationX = drift.value
            alpha = 1f - (abs(drift.value) / size.width.coerceAtLeast(1f)).coerceIn(0f, 0.6f)
        }
    LazyColumn(
        Modifier.fillMaxSize().then(swipe),
        state = list,
        contentPadding = PaddingValues(start = side, end = side, bottom = 40.dp),
    ) {
        item(key = "hero") {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 8.dp, top = top + 8.dp, end = 8.dp)) {
                    InkIconButton(InkIcons.Back, "Back", { nav.back() }, Modifier.size(44.dp))
                    Spacer(Modifier.weight(1f))
                    InkIconButton(InkIcons.Refresh, "Refresh", { onEvent(SeriesEvent.Refresh) }, Modifier.size(44.dp))
                }
                if (header != null || opening) {
                    Hero(series, header, state, peek, wide, copied, onEvent, nav, copy)
                } else {
                    Trouble(state, onEvent)
                }
            }
        }
        if (header == null) {
            if (opening) {
                item(key = "tabs-wait") { TabsSkeleton() }
                item(key = "chapters-wait") { ChapterSkeleton() }
            }
            return@LazyColumn
        }
        if (movie) {
            item(key = "gap") { Spacer(Modifier.height(12.dp)) }
            aboutItems(header, state, onEvent, series, nav, about, onAbout, Modifier, first = false, onTrailer, onPhoto)
            return@LazyColumn
        }
        stickyHeader(key = "tabs") {
            val episodes = if (video) "Episodes" else "Chapters"

            val items =
                tabs.map {
                    when (it) {
                        SeriesTab.Chapters -> InkTabItem(episodes, state.chapters.total.takeIf { n -> n > 0 })
                        SeriesTab.Volumes -> InkTabItem("Volumes", state.volumes?.total?.takeIf { n -> n > 0 })
                        SeriesTab.About -> InkTabItem("About")
                    }
                }
            Column(
                Modifier
                    .fillMaxWidth()
                    .graphicsLayer { translationY = push() }
                    .drawBehind {
                        val p = push()
                        drawRect(c.paper, topLeft = Offset(0f, -p), size = size.copy(height = size.height + p))
                    },
            ) {
                InkTabs(items, at, { choose(tabs[it]) }, Modifier.padding(top = 4.dp))
            }
        }
        when (tab) {
            SeriesTab.Chapters -> {
                val chapters = state.chapters
                val filters = state.filters
                if (chapters.total > 0) {
                    item(key = "chapter-tools") {
                        Box(drifting) {
                            ListTools(
                                chapters.languages,
                                filters.language,
                                filters.sort,
                                chapters.canSort,
                                onEvent,
                                canDownload = state.canDownload && !video,
                                downloaded = state.downloadedCount,
                            )
                        }
                    }
                }
                if (seasons.isNotEmpty()) {
                    item(key = "seasons") { Box(drifting) { SeasonChips(seasons, season) { seasonPicked = it } } }
                }
                val rows = if (season == null) chapters.rows else chapters.rows.filter { it.season == season }
                if (chapters.isLoading && rows.isEmpty()) {
                    item(key = "chapters-wait") { ChapterSkeleton(drifting) }
                } else if (rows.isEmpty() && filters.language != null && chapters.total > 0) {
                    item(key = "chapters-language") {
                        Quiet("None in ${languageName(filters.language!!)}.", action = "Show all", modifier = drifting) {
                            onEvent(SeriesEvent.SelectLanguage(null))
                        }
                    }
                } else if (rows.isEmpty() && chapters.rows.isNotEmpty()) {
                    item(key = "season-none") { Quiet("None in this season with these filters.", action = null, modifier = drifting) {} }
                } else if (rows.isEmpty()) {
                    item(key = "chapters-none") {
                        Quiet(
                            when {
                                chapters.error != null && video -> "The episodes did not load."
                                chapters.error != null -> "The chapters did not load."
                                video -> "No episodes listed yet."
                                else -> "No chapters listed yet."
                            },
                            action = if (chapters.error != null) "Try again" else null,
                            modifier = drifting,
                        ) { onEvent(SeriesEvent.Refresh) }
                    }
                }
                // The language goes on each row only while chapters of several languages are listed together.
                val showLanguage = chapters.languages.size > 1 && filters.language == null
                items(rows, key = { it.id }) { row ->
                    Box(Modifier.animateItem().then(drifting)) {
                        Chapter(row, video, showLanguage, now, series.sourceId, onEvent, canDownload = state.canDownload && !video)
                    }
                }
            }

            SeriesTab.Volumes -> {
                val volumes = state.volumes
                when {
                    volumes == null || (volumes.isLoading && volumes.rows.isEmpty()) -> {
                        item(key = "volumes-wait") { ChapterSkeleton(drifting) }
                    }

                    volumes.rows.isEmpty() -> {
                        item(key = "volumes-none") {
                            Quiet(
                                if (volumes.failed) "The volumes did not load." else "No volumes listed.",
                                action = if (volumes.failed) "Try again" else null,
                                modifier = drifting,
                            ) { onEvent(SeriesEvent.RetryVolumes) }
                        }
                    }

                    else -> {
                        item(key = "volume-tools") {
                            Box(drifting) { ListTools(emptyList(), null, state.filters.sort, canSort = true, onEvent = onEvent) }
                        }
                        val columns = volumeColumns((width - InkSpace.Gutter * 2).value)
                        val headers = header.cover?.headers
                        items(volumes.rows.chunked(columns), key = { "volumes-" + it.first().id }) { line ->
                            Row(
                                Modifier
                                    .animateItem()
                                    .then(drifting)
                                    .padding(start = InkSpace.Gutter, end = InkSpace.Gutter, top = 10.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(VOLUME_GAP),
                            ) {
                                for (row in line) {
                                    VolumeCard(
                                        row,
                                        series.sourceId,
                                        headers,
                                        { onEvent(SeriesEvent.OpenVolume(row.id)) },
                                        Modifier.weight(1f),
                                    )
                                }
                                repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }

            SeriesTab.About -> {
                aboutItems(header, state, onEvent, series, nav, about, onAbout, drifting, first = true, onTrailer, onPhoto)
            }
        }
    }
}

// The top of the page: cover, kicker, title and author, the two buttons and the top genres. A wide window sets the buttons and
// genres beside the cover. While the source answers the same layout is drawn with soft blocks where words will be, so nothing
// moves when they arrive.
@Composable
private fun Hero(
    series: SeriesRef,
    header: SeriesHeader?,
    state: SeriesUiState,
    peek: SeriesPeek?,
    wide: Boolean,
    copied: Boolean,
    onEvent: (SeriesEvent) -> Unit,
    nav: InkNavigator,
    copy: (String) -> Unit,
) {
    val c = Ink.colors
    val glow = rememberShimmer()
    val cover = if (header != null) header.cover else peek?.cover
    val blurred = header?.coverBlurred == true
    val title = header?.title ?: peek?.title
    val size = if (wide) 36 else 30
    val actions: @Composable (PaddingValues) -> Unit = { pad ->
        Row(Modifier.padding(pad), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val main = if (wide) Modifier.width(RESUME_WIDE) else Modifier.weight(1f)
            if (header != null) {
                val video = header.medium == SourceMedium.Video
                val movie = video && !state.chapters.isLoading && state.chapters.total == 1
                ResumeButton(state.resume, video, movie, main) { onEvent(SeriesEvent.Resume) }
                LibraryButton(state.library.inLibrary, !state.library.isBusy) { onEvent(SeriesEvent.ToggleLibrary) }
            } else {
                Box(main.height(BUTTON_HEIGHT).clip(InkShapes.Pill).inkShimmer(glow))
                Box(Modifier.size(LIBRARY_WIDTH, BUTTON_HEIGHT).clip(InkShapes.Pill).inkShimmer(glow))
            }
        }
    }
    val chips: @Composable (PaddingValues) -> Unit = { pad ->
        when {
            header == null -> ChipsSkeleton(glow, pad)
            header.tags.isNotEmpty() -> GenreLine(header.tags.take(TOP_GENRES), series, nav, pad)
        }
    }
    Column {
        Row(Modifier.padding(start = InkSpace.Gutter, end = InkSpace.Gutter, top = 8.dp)) {
            Box(
                Modifier
                    .width(if (wide) COVER_WIDE else COVER_WIDTH)
                    .aspectRatio(2f / 3f)
                    .sharedCover(series.takeIf { !blurred && cover != null })
                    .clip(InkShapes.Cover)
                    .border(1.dp, c.hairline, InkShapes.Cover)
                    .clickable(enabled = blurred) { onEvent(SeriesEvent.RevealCover) },
            ) {
                if (cover != null ||
                    header != null
                ) {
                    InkImage(cover, Modifier.fillMaxSize(), blurred)
                } else {
                    Box(Modifier.fillMaxSize().inkShimmer(glow))
                }
            }
            Spacer(Modifier.width(if (wide) 24.dp else 16.dp))
            Column(Modifier.weight(1f)) {
                if (header != null) {
                    // The kicker says the title was copied for a moment, so nothing under it moves.
                    InkKicker(
                        if (copied) "Title copied" else listOf(header.sourceName, mediumWord(header.medium)).joinToString(" · "),
                        color = if (copied) c.seal else c.muted,
                    )
                } else {
                    Line(glow, 0.55f, 14.sp, 9.dp)
                }
                Spacer(Modifier.height(10.dp))
                if (title != null) {
                    // Tapping the title copies it, for searching elsewhere.
                    BasicText(
                        title,
                        Modifier.clickable(enabled = header != null, onClickLabel = "Copy title") { copy(title) },
                        style = InkText.display(size),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Line(glow, 0.9f, size.sp * 1.02f, 22.dp)
                    Line(glow, 0.6f, size.sp * 1.02f, 22.dp)
                }
                val author = header?.author?.takeIf { it.isNotBlank() }
                if (author != null) {
                    Spacer(Modifier.height(8.dp))
                    BasicText(author, style = InkText.small(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                } else if (header == null) {
                    Spacer(Modifier.height(8.dp))
                    Line(glow, 0.4f, 18.sp, 11.dp)
                }
                if (wide) {
                    actions(PaddingValues(top = 24.dp, bottom = 4.dp))
                    chips(PaddingValues(0.dp))
                }
            }
        }
        if (!wide) {
            actions(PaddingValues(start = InkSpace.Gutter, end = InkSpace.Gutter, top = 20.dp, bottom = 8.dp))
            chips(PaddingValues(horizontal = InkSpace.Gutter))
        }
        Spacer(Modifier.height(if (wide) 16.dp else 4.dp))
    }
}

// The way in: the seal pill that reads or watches, with the chapter it opens under the verb so a long name never cuts it.
@Composable
private fun ResumeButton(
    resume: ResumeAction?,
    video: Boolean,
    movie: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val c = Ink.colors
    val verb =
        when {
            resume == null -> if (video) "Watch" else "Read"
            movie -> if (resume.isContinue) "Continue watching" else "Watch"
            resume.isContinue -> "Continue"
            video -> "Start watching"
            else -> "Start reading"
        }
    val where =
        if (resume == null) {
            null
        } else if (movie) {
            (resume.progressFraction * 100).toInt().takeIf { resume.isContinue && it in 1..99 }?.let { "$it% watched" }
        } else {
            listOfNotNull(
                resume.chapterTitle.takeIf { it.isNotBlank() },
                (resume.progressFraction * 100).toInt().takeIf { resume.isContinue && it in 1..99 }?.let { "$it%" },
            ).joinToString(" · ").ifEmpty { null }
        }
    val enabled = resume != null
    val words = c.onSeal.copy(alpha = if (enabled) 1f else 0.5f)
    Row(
        modifier
            .height(BUTTON_HEIGHT)
            .clip(InkShapes.Pill)
            .background(c.seal.copy(alpha = if (enabled) 1f else 0.5f))
            .inkClickable(enabled = enabled, role = Role.Button, scale = 0.97f, onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        InkIcon(if (video) InkIcons.Play else InkIcons.Read, tint = words, size = 18.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f, fill = false)) {
            BasicText(verb, style = InkText.action().copy(color = words), maxLines = 1, overflow = TextOverflow.Ellipsis)
            where?.let {
                BasicText(
                    it,
                    style = InkText.small().copy(color = words.copy(alpha = 0.8f), fontSize = 12.sp, lineHeight = 15.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun LibraryButton(
    saved: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val c = Ink.colors
    val ink = c.ink.copy(alpha = if (enabled) 1f else 0.5f)
    Row(
        Modifier
            .widthIn(min = LIBRARY_WIDTH)
            .height(BUTTON_HEIGHT)
            .clip(InkShapes.Pill)
            .background(c.tile)
            .border(1.dp, c.hairline, InkShapes.Pill)
            .inkClickable(enabled = enabled, role = Role.Button, scale = 0.97f, onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        InkIcon(if (saved) InkIcons.Check else InkIcons.Plus, tint = if (saved) c.seal else ink, size = 18.dp)
        Spacer(Modifier.width(8.dp))
        BasicText(if (saved) "In library" else "Add", style = InkText.action().copy(color = ink), maxLines = 1)
    }
}

// Failed, hidden or without its source: the way back stays at the top and the words sit in the middle of the page.
@Composable
private fun LazyItemScope.Trouble(
    state: SeriesUiState,
    onEvent: (SeriesEvent) -> Unit,
) {
    Box(Modifier.fillParentMaxHeight(0.8f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        when (state.phase) {
            SeriesPhase.Blocked -> {
                InkEmpty("Hidden", "Your content settings hide this title.")
            }

            SeriesPhase.SourceUnavailable -> {
                InkEmpty("Its source is off", "Install or switch on the source to open this title.")
            }

            else -> {
                val origin = state.error.checkOrigin()
                val pass = rememberPassCheck(origin) { onEvent(SeriesEvent.Retry) }
                InkEmpty(
                    if (origin != null) "A security check" else "Could not open it",
                    if (origin != null) checkWords(origin) else "The source did not answer.",
                    action = if (pass != null) PASS_CHECK else "Try again",
                    onAction = pass ?: { onEvent(SeriesEvent.Retry) },
                )
            }
        }
    }
}

// The About half: the whole synopsis, every genre, then the facts and what the databases know.
@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.aboutItems(
    header: SeriesHeader,
    state: SeriesUiState,
    onEvent: (SeriesEvent) -> Unit,
    series: SeriesRef,
    nav: InkNavigator,
    about: MetadataUiState,
    onAbout: (MetadataEvent) -> Unit,
    drifting: Modifier,
    first: Boolean,
    onTrailer: (String) -> Unit,
    onPhoto: (Int) -> Unit,
) {
    val synopsis = header.synopsis?.trim()?.takeIf { it.isNotBlank() }
    if (synopsis != null) {
        item(key = "synopsis") {
            AboutPart("Synopsis", Modifier.animateItem().then(drifting), rule = !first) {
                var overflows by remember(synopsis) { mutableStateOf(false) }
                BasicText(
                    synopsis,
                    Modifier
                        .padding(horizontal = InkSpace.Gutter)
                        .clickable(enabled = overflows || state.synopsisExpanded) { onEvent(SeriesEvent.ToggleSynopsis) },
                    style = InkText.body(),
                    maxLines = if (state.synopsisExpanded) Int.MAX_VALUE else SYNOPSIS_LINES,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (!state.synopsisExpanded) overflows = it.hasVisualOverflow },
                )
                if (overflows || state.synopsisExpanded) {
                    AboutLink(if (state.synopsisExpanded) "Less" else "Read more") { onEvent(SeriesEvent.ToggleSynopsis) }
                }
            }
        }
    }
    if (header.tags.size > TOP_GENRES) {
        item(key = "all-genres") {
            AboutPart("Genres", Modifier.animateItem().then(drifting), rule = synopsis != null || !first) {
                Genres(header.tags, series, nav)
            }
        }
    }
    item(key = "about") {
        Box(Modifier.animateItem().then(drifting)) {
            SeriesAbout(header, about, onAbout, rule = synopsis != null || header.tags.size > TOP_GENRES || !first)
        }
    }
    extrasItems(header, series, nav, drifting, onTrailer, onPhoto)
}

// The top genres on one line that scrolls sideways, so the header is always the same height.
@Composable
private fun GenreLine(
    tags: List<String>,
    series: SeriesRef,
    nav: InkNavigator,
    pad: PaddingValues,
) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(pad), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tags.forEach { GenreChip(it, series, nav) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Genres(
    tags: List<String>,
    series: SeriesRef,
    nav: InkNavigator,
) {
    FlowRow(Modifier.padding(horizontal = InkSpace.Gutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tags.forEach { GenreChip(it, series, nav) }
    }
}

// A genre that opens the source filtered to it. The pill is drawn smaller than the 44 point box it sits in, so a finger finds it.
@Composable
private fun GenreChip(
    tag: String,
    series: SeriesRef,
    nav: InkNavigator,
) {
    val c = Ink.colors
    Box(
        Modifier
            .heightIn(min = CHIP_TOUCH)
            .clickable(onClickLabel = "Browse $tag", role = Role.Button) { nav.push(InkPage.Source(series.sourceId, genre = tag)) },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            tag,
            Modifier
                .height(CHIP_HEIGHT)
                .clip(InkShapes.Pill)
                .background(c.tile)
                .border(1.dp, c.hairline, InkShapes.Pill)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            style = InkText.small().copy(color = c.text),
            maxLines = 1,
        )
    }
}

@Composable
private fun ChipsSkeleton(
    glow: State<Float>,
    pad: PaddingValues,
) {
    Row(Modifier.padding(pad), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(68, 82, 74).forEach {
            Box(Modifier.height(CHIP_TOUCH), contentAlignment = Alignment.Center) {
                Box(Modifier.size(width = it.dp, height = CHIP_HEIGHT).clip(InkShapes.Pill).inkShimmer(glow))
            }
        }
    }
}

// The tabs while the source answers: soft blocks where the names will be, on the same hairline, so nothing moves when they come.
@Composable
private fun TabsSkeleton() {
    val glow = rememberShimmer()
    val c = Ink.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .height(48.dp)
            .drawBehind { drawRect(c.hairline, Offset(0f, size.height - 1.dp.toPx()), size.copy(height = 1.dp.toPx())) }
            .padding(horizontal = InkSpace.Gutter),
        horizontalArrangement = Arrangement.spacedBy(26.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(92, 52).forEach { Box(Modifier.size(width = it.dp, height = 12.dp).clip(InkShapes.Pill).inkShimmer(glow)) }
    }
}

// Rows the shape of [Chapter], so the list fills in place.
@Composable
private fun ChapterSkeleton(modifier: Modifier = Modifier) {
    val glow = rememberShimmer()
    Column(modifier) {
        listOf(0.62f, 0.8f, 0.5f, 0.72f, 0.58f, 0.76f, 0.66f).forEach { width ->
            Row(Modifier.padding(horizontal = InkSpace.Gutter, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(17.dp))
                Box(Modifier.width(56.dp)) { Line(glow, 0.45f, 14.sp, 9.dp) }
                Box(Modifier.weight(1f)) { Line(glow, width, 20.sp, 12.dp) }
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(18.dp).clip(CircleShape).inkShimmer(glow))
                }
            }
            InkRule(Modifier.padding(start = InkSpace.Gutter))
        }
    }
}

// A soft block as tall as a line of text of [lineHeight], so it takes the room the words will.
@Composable
private fun Line(
    glow: State<Float>,
    fraction: Float,
    lineHeight: TextUnit,
    bar: Dp,
) {
    val height = with(LocalDensity.current) { lineHeight.toDp() }
    Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.CenterStart) {
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .height(bar)
                .clip(InkShapes.Pill)
                .inkShimmer(glow),
        )
    }
}

// A line of words where a list is empty, with a way to try again when something failed.
@Composable
private fun Quiet(
    words: String,
    action: String?,
    modifier: Modifier,
    onAction: () -> Unit,
) {
    Column(modifier.fillMaxWidth().padding(vertical = 24.dp)) {
        BasicText(words, Modifier.padding(horizontal = InkSpace.Gutter), style = InkText.body())
        if (action != null) AboutLink(action, onAction)
    }
}

@Composable
private fun Chapter(
    row: ChapterRow,
    video: Boolean,
    showLanguage: Boolean,
    now: Long,
    sourceId: String,
    onEvent: (SeriesEvent) -> Unit,
    canDownload: Boolean = false,
) {
    val c = Ink.colors
    val downloaded = row.download?.status == DownloadStatus.Completed
    // A swipe to the right past the mark downloads the chapter, or removes a downloaded one. Left is the tabs' own swipe.
    var drag by remember(row.id) { mutableFloatStateOf(0f) }
    val reach = with(LocalDensity.current) { SWIPE_REACH.toPx() }
    val armed = drag >= reach
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val swipe =
        if (!canDownload) {
            Modifier
        } else {
            Modifier.pointerInput(row.id, downloaded) {
                val edge = EDGE.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // Never from the left edge, where iOS goes back.
                    if (down.position.x < edge) return@awaitEachGesture
                    val start =
                        awaitHorizontalTouchSlopOrCancellation(down.id) { change, over -> if (over > 0f) change.consume() }
                            ?: return@awaitEachGesture
                    var past = false
                    horizontalDrag(start.id) { change ->
                        drag = (drag + change.positionChange().x).coerceIn(0f, reach * 1.35f)
                        if ((drag >= reach) != past) {
                            past = drag >= reach
                            if (past) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        change.consume()
                    }
                    if (past) {
                        onEvent(
                            if (downloaded) SeriesEvent.DeleteDownloads(listOf(row.id)) else SeriesEvent.DownloadChapters(listOf(row.id)),
                        )
                    }
                    scope.launch { animate(drag, 0f, animationSpec = InkMotion.standard()) { v, _ -> drag = v } }
                }
            }
        }
    Box(Modifier.fillMaxWidth().then(swipe)) {
        if (drag > 0f) {
            Row(
                Modifier
                    .matchParentSize()
                    .background(if (armed) c.seal else c.wash)
                    .padding(horizontal = InkSpace.Gutter),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val ink = if (armed) c.onSeal else c.seal
                InkIcon(if (downloaded) InkIcons.Close else InkIcons.Download, tint = ink, size = 20.dp)
                Spacer(Modifier.width(8.dp))
                BasicText(if (downloaded) "Remove" else "Download", style = InkText.action().copy(color = ink))
            }
        }
        ChapterBody(row, video, showLanguage, now, sourceId, onEvent, Modifier.graphicsLayer { translationX = drag }.background(c.paper))
    }
}

@Composable
private fun ChapterBody(
    row: ChapterRow,
    video: Boolean,
    showLanguage: Boolean,
    now: Long,
    sourceId: String,
    onEvent: (SeriesEvent) -> Unit,
    modifier: Modifier,
) {
    val c = Ink.colors
    Column(modifier.fillMaxWidth().inkClickable(role = Role.Button, scale = 1f) { onEvent(SeriesEvent.OpenChapter(row.id)) }) {
        Row(Modifier.padding(horizontal = InkSpace.Gutter, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            // The seal dot marks where Continue opens.
            Box(Modifier.size(7.dp).clip(CircleShape).background(if (row.isResume) c.seal else Color.Transparent))
            Spacer(Modifier.width(10.dp))
            BasicText(
                row.numberText,
                Modifier.width(56.dp),
                style = InkText.kicker().copy(color = if (row.isRead) c.muted else c.text),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val picture = row.thumbnail
            if (picture != null) {
                // An episode's still is wide; any other picture is a cover.
                InkImage(
                    ImageRef(url = picture, sourceId = sourceId),
                    Modifier
                        .width(if (video) 88.dp else 36.dp)
                        .aspectRatio(if (video) 16f / 9f else 2f / 3f)
                        .clip(InkShapes.Cover),
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                BasicText(
                    row.title,
                    style = InkText.title().copy(color = if (row.isRead) c.muted else c.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub =
                    listOfNotNull(
                        row.language?.takeIf { showLanguage }?.let(::languageName),
                        row.scanlator,
                        row.timeEpochMillis?.takeIf { it in 1..now }?.let { chapterAge(it, now) },
                        row.lockedCountdown,
                    ).joinToString(" · ")
                if (sub.isNotEmpty()) BasicText(sub, style = InkText.small(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!video) row.download?.let { DownloadMark(it) { onEvent(SeriesEvent.DownloadChapters(listOf(row.id))) } }
            // A book for chapters; an episode is watched, so it gets the eye.
            InkIconButton(
                when {
                    row.isRead -> InkIcons.Check
                    video -> InkIcons.Eye
                    else -> InkIcons.Read
                },
                when {
                    video && row.isRead -> "Mark unwatched"
                    video -> "Mark watched"
                    row.isRead -> "Mark unread"
                    else -> "Mark read"
                },
                { onEvent(SeriesEvent.SetChapterRead(row.id, !row.isRead)) },
                Modifier.size(44.dp),
                tint = if (row.isRead) c.seal else c.muted,
            )
        }
        InkRule(Modifier.padding(start = InkSpace.Gutter))
    }
}

// Where a chapter's download stands, beside its read mark: a ring while it loads, the arrow in the seal once it is here, and a
// retry when it failed.
@Composable
private fun DownloadMark(
    download: ChapterDownload,
    onRetry: () -> Unit,
) {
    val c = Ink.colors
    when (download.status) {
        DownloadStatus.Completed -> {
            InkIcon(InkIcons.Download, Modifier.padding(horizontal = 4.dp), tint = c.seal, size = 16.dp, description = "Downloaded")
        }

        DownloadStatus.Failed -> {
            InkIconButton(InkIcons.Refresh, "Download again", onRetry, Modifier.size(40.dp), tint = c.danger)
        }

        else -> {
            val done = if (download.status == DownloadStatus.Downloading) download.progress ?: 0f else 0f
            val track = c.hairline
            val seal = c.seal
            Canvas(Modifier.padding(horizontal = 6.dp).size(16.dp).semantics { contentDescription = "Downloading" }) {
                val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(track, style = stroke, radius = size.minDimension / 2 - stroke.width / 2)
                if (done > 0f) drawArc(seal, -90f, 360f * done.coerceIn(0f, 1f), false, style = stroke)
            }
        }
    }
}

private const val TOP_GENRES = 5
private const val COPIED_MS = 1600L
private const val BACKDROP_ALPHA = 0.55f
private const val PARALLAX = 0.4f
private const val FOLLOW = 0.35f
private const val SYNOPSIS_LINES = 8
private const val TABS_AT = 1
private val BACKDROP_HEIGHT = 300.dp
private val COVER_WIDTH = 124.dp
private val COVER_WIDE = 156.dp
private val MAX_WIDTH = 760.dp
private val WIDE = 600.dp
private val BUTTON_HEIGHT = 52.dp
private val LIBRARY_WIDTH = 128.dp
private val RESUME_WIDE = 280.dp
private val CHIP_HEIGHT = 32.dp
private val CHIP_TOUCH = 44.dp
private val SWIPE = 72.dp
private val SWIPE_REACH = 96.dp
private val EDGE = 24.dp
private val DRIFT_IN = 28.dp
private val VOLUME_GAP = 12.dp
