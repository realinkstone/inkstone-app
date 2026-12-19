package moe.boundless.ui.app.updates

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.feature.library.tabs.UpdatesDay
import moe.boundless.feature.library.tabs.UpdatesEvent
import moe.boundless.feature.library.tabs.UpdatesUiState
import moe.boundless.ui.app.CardMenuEntry
import moe.boundless.ui.app.LocalCopyText
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.LocalTitleMenu
import moe.boundless.ui.app.PosterGround
import moe.boundless.ui.app.library.CaptionMono
import moe.boundless.ui.app.library.HeroRecipes
import moe.boundless.ui.app.library.MessageToast
import moe.boundless.ui.app.library.ScrollRules
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.back
import moe.boundless.ui.app.resources.updates_check
import moe.boundless.ui.app.resources.updates_check_description
import moe.boundless.ui.app.resources.updates_checking
import moe.boundless.ui.app.resources.updates_checking_description
import moe.boundless.ui.app.resources.updates_day_earlier
import moe.boundless.ui.app.resources.updates_day_today
import moe.boundless.ui.app.resources.updates_day_week
import moe.boundless.ui.app.resources.updates_day_yesterday
import moe.boundless.ui.app.resources.updates_empty_action
import moe.boundless.ui.app.resources.updates_empty_body
import moe.boundless.ui.app.resources.updates_loading
import moe.boundless.ui.app.resources.updates_new_chapters
import moe.boundless.ui.app.resources.updates_new_word
import moe.boundless.ui.app.resources.updates_options
import moe.boundless.ui.app.resources.updates_options_description
import moe.boundless.ui.app.resources.updates_pinned
import moe.boundless.ui.app.resources.updates_row_copy
import moe.boundless.ui.app.resources.updates_row_open
import moe.boundless.ui.app.resources.updates_subtitle
import moe.boundless.ui.app.resources.updates_subtitle_none
import moe.boundless.ui.app.resources.updates_title
import moe.boundless.ui.app.wide.WideCells
import moe.boundless.ui.app.wide.WideSide
import moe.boundless.ui.app.wide.wideColumns
import moe.boundless.ui.app.wide.widePadding
import moe.boundless.ui.mint.AccentDot
import moe.boundless.ui.mint.Arrow
import moe.boundless.ui.mint.Entrances
import moe.boundless.ui.mint.FittedHeadline
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalCompactTops
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintDesktop
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMarkButton
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintNumeral
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.SweepStrip
import moe.boundless.ui.mint.fadeUp
import moe.boundless.ui.mint.rememberEntrances
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The padding a [MintTextAction] adds beside its words, so the last one in a bar can be pulled back to the gutter. */
private val ActionInset = 6.dp
private const val COVER_WIDTH_DP = 64
private const val COVER_ASPECT = 2f / 3f
private val CoverShape = RoundedCornerShape(4.dp)

/** The newest title stands as a poster this tall, and the page reads in a column no wider than [CONTENT_MAX_DP]. */
private const val FEATURE_HEIGHT_DP = 380
private const val CONTENT_MAX_DP = 760
private const val WIDE_FEATURE_HEIGHT_DP = 420
private const val TITLE_FADE_MS = 180

/**
 * The Updates tab in the Mint look, the same on every platform: the saved titles that gained episodes, newest first. The page is
 * headed by its name set across the width with the count under it; the newest title stands as a poster with its new episodes in
 * large figures, and the rest follow as covers with a figure each, under a figure and a word for each day when the feed is grouped.
 * A check now action and the feed options sit in the bar, which says the page's name once the headline has scrolled away. It shows
 * [state] and sends [onEvent]; opening a title is the host's. [onBack] is given when the page is pushed over the shell and null when
 * it is the tab. [contentPadding] carries the insets: its top clears the status bar, its bottom the bar at the foot of the app.
 * [animate] turns the motion off for tests and for reduced motion, and [listState] lets the host keep the place in the list.
 */
@Composable
public fun UpdatesScreen(
    state: UpdatesUiState,
    onEvent: (UpdatesEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
    listState: LazyListState = rememberLazyListState(),
) {
    var optionsOpen by rememberSaveable { mutableStateOf(false) }
    var clearOpen by rememberSaveable { mutableStateOf(false) }
    val direction = LocalLayoutDirection.current
    val bottomInset = contentPadding.calculateBottomPadding()
    val onCheck = remember(onEvent) { { onEvent(UpdatesEvent.CheckNow) } }
    val body = UpdatesRules.bodyOf(state)
    val headlineGonePx = with(LocalDensity.current) { HeroRecipes.HEADLINE_GONE_DP.dp.toPx() }
    val compact = LocalCompactTops.current
    val titleShown by remember(listState, body, headlineGonePx, compact) {
        derivedStateOf {
            val headed = body != UpdatesBody.Loading
            compact ||
                ScrollRules.titleShown(headed, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset, headlineGonePx)
        }
    }
    val desktop = LocalMintDesktop.current
    BoxWithConstraints(
        modifier.fillMaxSize().background(MintColors.Page).testTag(UpdatesTags.SCREEN),
        contentAlignment = Alignment.TopCenter,
    ) {
        val columns = wideColumns(maxWidth, desktop)
        Column(
            Modifier
                .then(if (columns > 1) Modifier else Modifier.widthIn(max = CONTENT_MAX_DP.dp))
                .fillMaxSize()
                .padding(
                    start = contentPadding.calculateStartPadding(direction),
                    end = contentPadding.calculateEndPadding(direction),
                    top = contentPadding.calculateTopPadding(),
                ),
        ) {
            val side = Modifier.widePadding(columns > 1)
            Column(side) {
                UpdatesBar(state = state, onBack = onBack, onOptions = { optionsOpen = true }, onCheck = onCheck, titleShown = titleShown)
                if (state.isChecking) SweepStrip(animate, Modifier.fillMaxWidth())
            }
            when (body) {
                UpdatesBody.Loading -> Box(Modifier.weight(1f).then(side)) { UpdatesLoading() }
                UpdatesBody.Empty -> Box(Modifier.weight(1f).then(side)) { UpdatesEmpty(state, onCheck, animate) }
                UpdatesBody.List -> UpdatesList(state, onEvent, listState, bottomInset, animate, columns, Modifier.weight(1f))
            }
        }
        MessageToast(
            message = state.message,
            onShown = { id -> onEvent(UpdatesEvent.MessageShown(id)) },
            animate = animate,
            modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 18.dp, vertical = 16.dp)
                    .padding(bottom = bottomInset),
        )
    }
    if (optionsOpen) {
        UpdatesOptionsSheet(
            state = state,
            onEvent = onEvent,
            onClear = { clearOpen = true },
            onDismiss = { optionsOpen = false },
            animate = animate,
        )
    }
    if (clearOpen) {
        ClearFeedDialog(
            onClear = { alsoBadges ->
                clearOpen = false
                optionsOpen = false
                onEvent(UpdatesEvent.ClearFeed(alsoBadges))
            },
            onDismiss = { clearOpen = false },
            animate = animate,
        )
    }
}

@Composable
private fun UpdatesBar(
    state: UpdatesUiState,
    onBack: (() -> Unit)?,
    onOptions: () -> Unit,
    onCheck: () -> Unit,
    titleShown: Boolean,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(MintMetrics.BarHeight)
            .padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter - ActionInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            MintMarkButton(
                stringResource(Res.string.back),
                onBack,
                Modifier.testTag(UpdatesTags.BACK),
                contentAlignment = Alignment.CenterStart,
            ) { Arrow(MintColors.Bone, Modifier.size(14.dp).rotate(180f)) }
        }
        BarTitle(stringResource(Res.string.updates_title), titleShown, Modifier.weight(1f))
        MintTextAction(
            stringResource(Res.string.updates_options),
            onOptions,
            Modifier.testTag(UpdatesTags.OPTIONS_BUTTON),
            description = stringResource(Res.string.updates_options_description),
        )
        MintTextAction(
            stringResource(if (state.isChecking) Res.string.updates_checking else Res.string.updates_check),
            onCheck,
            Modifier.testTag(UpdatesTags.CHECK_BUTTON),
            enabled = !state.isChecking,
            description =
                stringResource(
                    if (state.isChecking) Res.string.updates_checking_description else Res.string.updates_check_description,
                ),
        )
    }
}

/** The page's name in the bar: it fades in once the headline has scrolled away, and says nothing to a screen reader before. */
@Composable
private fun BarTitle(
    text: String,
    shown: Boolean,
    modifier: Modifier,
) {
    val fade by animateFloatAsState(if (shown) 1f else 0f, tween(TITLE_FADE_MS), label = "updatesBarTitle")
    Box(
        modifier
            .graphicsLayer { alpha = fade }
            .then(if (shown) Modifier else Modifier.clearAndSetSemantics {}),
    ) {
        MonoLabel(text, Modifier.semantics { heading() }, MintColors.Bone)
    }
}

/** The page's name set across the width, with the count of titles (or that all is read) under it. */
@Composable
private fun UpdatesHeadline(
    subtitle: UpdatesSubtitle?,
    animate: Boolean,
) {
    // Compact: the name is the bar's alone; the count line stays, since the bar does not say it.
    val compact = LocalCompactTops.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter, top = 4.dp, bottom = if (compact) 10.dp else 18.dp),
    ) {
        if (!compact) {
            FittedHeadline(
                text = stringResource(Res.string.updates_title),
                modifier = Modifier.fillMaxWidth(),
                largest = HeroRecipes.HEADLINE_LARGEST_SP.sp,
                animate = animate,
            )
        }
        when (subtitle) {
            null -> {}

            UpdatesSubtitle.CaughtUp -> {
                MonoLabel(
                    stringResource(Res.string.updates_subtitle_none),
                    Modifier.padding(top = if (compact) 4.dp else 12.dp).testTag(UpdatesTags.SUBTITLE),
                )
            }

            is UpdatesSubtitle.Titles -> {
                MonoLabel(
                    pluralStringResource(Res.plurals.updates_subtitle, subtitle.count, subtitle.count),
                    Modifier.padding(top = if (compact) 4.dp else 12.dp).testTag(UpdatesTags.SUBTITLE),
                )
            }
        }
    }
}

private const val LOADING_ROWS = 7

@Composable
private fun UpdatesLoading() {
    // Rows of the surface tone where the feed will be, so the page holds its shape, and the word stays for a screen reader.
    Column(
        Modifier.fillMaxSize().padding(horizontal = MintMetrics.Gutter, vertical = 8.dp).testTag(UpdatesTags.LOADING),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        MonoLabel(stringResource(Res.string.updates_loading))
        repeat(LOADING_ROWS) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.width(56.dp).aspectRatio(COVER_ASPECT).background(MintColors.Surface.copy(alpha = 0.6f)))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.fillMaxWidth(0.7f).height(12.dp).background(MintColors.Surface.copy(alpha = 0.6f)))
                    Box(Modifier.fillMaxWidth(0.4f).height(9.dp).background(MintColors.Surface.copy(alpha = 0.6f)))
                }
            }
        }
    }
}

@Composable
private fun UpdatesEmpty(
    state: UpdatesUiState,
    onCheck: () -> Unit,
    animate: Boolean,
) {
    val fonts = LocalMintFonts.current
    Column(Modifier.fillMaxSize().testTag(UpdatesTags.EMPTY)) {
        UpdatesHeadline(UpdatesRules.subtitleOf(state), animate)
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = MintMetrics.Gutter),
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        ) {
            MintNumeral("00", Modifier.clearAndSetSemantics {}, size = 120.sp, color = MintColors.Dim)
            BasicText(stringResource(Res.string.updates_empty_body), Modifier.widthIn(max = 560.dp), style = MintType.body(fonts))
            MintButton(stringResource(Res.string.updates_empty_action), onCheck, Modifier.testTag(UpdatesTags.EMPTY_ACTION))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UpdatesList(
    state: UpdatesUiState,
    onEvent: (UpdatesEvent) -> Unit,
    listState: LazyListState,
    bottomInset: Dp,
    animate: Boolean,
    columns: Int,
    modifier: Modifier,
) {
    val entrances = rememberEntrances()
    val subtitle = UpdatesRules.subtitleOf(state)
    val side = Modifier.widePadding(columns > 1)
    LazyColumn(
        modifier = modifier.fillMaxSize().testTag(UpdatesTags.LIST),
        state = listState,
        contentPadding = PaddingValues(bottom = bottomInset + 24.dp),
    ) {
        item(key = "headline", contentType = "headline") { Box(side) { UpdatesHeadline(subtitle, animate) } }
        var before = 0
        for (group in state.groups) {
            val day = group.day
            val first = before
            before += group.rows.size
            if (day != null) {
                stickyHeader(key = "day:$day", contentType = "header") { Box(side) { DayHeader(day, group.rows.size) } }
            }
            if (columns > 1) {
                // The newest title keeps its poster across the width; the rest sit in lines of [columns].
                val featured = first == 0 && group.rows.isNotEmpty()
                val rest = if (featured) group.rows.drop(1) else group.rows
                val start = if (featured) 1 else first
                if (featured) {
                    val row = group.rows.first()
                    val onOpen = { onEvent(UpdatesEvent.OpenTitle(row.series)) }
                    item(key = UpdatesRules.rowKey(row), contentType = "feature") {
                        UpdateFeature(row = row, onOpen = onOpen, entrances = entrances, animate = animate, wide = true)
                    }
                }
                itemsIndexed(
                    rest.chunked(columns),
                    key = { _, line -> UpdatesRules.rowKey(line.first()) },
                    contentType = { _, _ -> "line" },
                ) { at, line ->
                    WideCells(columns, line.size, side) { cell ->
                        val row = line[cell]
                        UpdateRow(
                            row = row,
                            onOpen = { onEvent(UpdatesEvent.OpenTitle(row.series)) },
                            entrances = entrances,
                            place = start + at * columns + cell,
                            animate = animate,
                        )
                    }
                }
            } else {
                itemsIndexed(
                    group.rows,
                    key = { _, row -> UpdatesRules.rowKey(row) },
                    contentType = { index, _ -> if (first + index == 0) "feature" else "row" },
                ) { index, row ->
                    val place = first + index
                    val onOpen = { onEvent(UpdatesEvent.OpenTitle(row.series)) }
                    if (place == 0) {
                        UpdateFeature(row = row, onOpen = onOpen, entrances = entrances, animate = animate)
                    } else {
                        UpdateRow(row = row, onOpen = onOpen, entrances = entrances, place = place, animate = animate)
                    }
                }
            }
        }
    }
}

/** A day of the feed: how many titles it holds in large figures, then its name in mono. It stays pinned while its titles scroll. */
@Composable
private fun DayHeader(
    day: UpdatesDay,
    count: Int,
) {
    val words =
        stringResource(
            when (day) {
                UpdatesDay.Today -> Res.string.updates_day_today
                UpdatesDay.Yesterday -> Res.string.updates_day_yesterday
                UpdatesDay.ThisWeek -> Res.string.updates_day_week
                UpdatesDay.Earlier -> Res.string.updates_day_earlier
            },
        )
    Row(
        Modifier
            .fillMaxWidth()
            .background(MintColors.Page)
            .padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter, top = 20.dp, bottom = 8.dp)
            .testTag(UpdatesTags.day(day)),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        MintNumeral(count.toString().padStart(2, '0'), size = 40.sp, color = MintColors.Dim)
        MonoLabel(words, Modifier.padding(bottom = 3.dp).semantics { heading() }, MintColors.Bone)
    }
}

/** The menu a title offers, wrapped round [content] by the host: open it, and copy its name where the host can copy. */
@Composable
private fun TitleMenu(
    row: LibraryRow,
    onOpen: () -> Unit,
    content: @Composable () -> Unit,
) {
    val wrap = LocalTitleMenu.current
    val copy = LocalCopyText.current
    val openWords = stringResource(Res.string.updates_row_open)
    val copyWords = stringResource(Res.string.updates_row_copy)
    wrap(
        {
            buildList {
                add(CardMenuEntry(openWords, onClick = onOpen))
                if (copy != null) add(CardMenuEntry(copyWords) { copy(row.title) })
            }
        },
        content,
    )
}

/**
 * The newest title of the feed as a poster: its cover across the width with the source and the name over it, and how many episodes
 * are new in the accent, the one strong object of the page. A tap opens it.
 */
@Composable
private fun UpdateFeature(
    row: LibraryRow,
    onOpen: () -> Unit,
    entrances: Entrances,
    animate: Boolean,
    wide: Boolean = false,
) {
    val fonts = LocalMintFonts.current
    val accent = LocalMintAccent.current
    val ref = remember(row.coverUrl, row.coverHeaders, row.series) { row.coverRef() }
    val pinned = stringResource(Res.string.updates_pinned)
    val newWords = pluralStringResource(Res.plurals.updates_new_chapters, row.newChapterCount, row.newChapterCount)
    TitleMenu(row, onOpen) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (wide) WIDE_FEATURE_HEIGHT_DP.dp else FEATURE_HEIGHT_DP.dp)
                .fadeUp(entrances, UpdatesRules.rowKey(row), index = 0, animate = animate)
                .testTag(UpdatesTags.row(row.series.sourceId, row.series.mangaId))
                .clickable(onClick = onOpen),
        ) {
            PosterGround(ref = ref, blurred = false, modifier = Modifier.fillMaxSize())
            Row(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(
                        start = if (wide) MintMetrics.Gutter + WideSide else MintMetrics.Gutter,
                        end = if (wide) MintMetrics.Gutter + WideSide else MintMetrics.Gutter,
                        bottom = 24.dp,
                    ),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        if (row.pinned) AccentDot(Modifier.semantics { contentDescription = pinned })
                        MonoLabel(row.sourceLabel, Modifier.weight(1f, fill = false), MintColors.Bone)
                    }
                    BasicText(
                        row.title,
                        Modifier.padding(top = 8.dp),
                        style = MintType.figure(fonts).copy(fontSize = 30.sp, lineHeight = 32.sp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MintNumeral(
                        "+${row.newChapterCount}",
                        Modifier.semantics { contentDescription = newWords },
                        size = 72.sp,
                        color = accent,
                    )
                    MonoLabel(stringResource(Res.string.updates_new_word), color = MintColors.Bone)
                }
            }
        }
    }
}

/** One title of the feed: its cover, its name and source, and how many episodes are new in large figures. A tap opens it. */
@Composable
private fun UpdateRow(
    row: LibraryRow,
    onOpen: () -> Unit,
    entrances: Entrances,
    place: Int,
    animate: Boolean,
) {
    val cover = LocalCover.current
    val fonts = LocalMintFonts.current
    val ref = remember(row.coverUrl, row.coverHeaders, row.series) { row.coverRef() }
    val pinned = stringResource(Res.string.updates_pinned)
    val newWords = pluralStringResource(Res.plurals.updates_new_chapters, row.newChapterCount, row.newChapterCount)
    TitleMenu(row, onOpen) {
        Column(
            Modifier
                .fillMaxWidth()
                .fadeUp(entrances, UpdatesRules.rowKey(row), index = place, animate = animate)
                .testTag(UpdatesTags.row(row.series.sourceId, row.series.mangaId)),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpen)
                    .padding(horizontal = MintMetrics.Gutter, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .width(COVER_WIDTH_DP.dp)
                        .aspectRatio(COVER_ASPECT)
                        .clip(CoverShape)
                        .background(MintColors.Surface),
                ) { cover(ref, false, Modifier.fillMaxSize()) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        if (row.pinned) AccentDot(Modifier.semantics { contentDescription = pinned })
                        BasicText(
                            row.title,
                            Modifier.weight(1f, fill = false),
                            style =
                                MintType.title(fonts).copy(
                                    fontSize = 17.sp,
                                    lineHeight = 22.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    CaptionMono(row.sourceLabel)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MintNumeral("+${row.newChapterCount}", Modifier.semantics { contentDescription = newWords }, size = 30.sp)
                    CaptionMono(stringResource(Res.string.updates_new_word))
                }
            }
            Hairline(Modifier.padding(horizontal = MintMetrics.Gutter))
        }
    }
}

/** The reference a row's cover is loaded from, or null for a title with none. */
private fun LibraryRow.coverRef(): ImageRef? =
    coverUrl?.takeIf { it.isNotBlank() }?.let { ImageRef(url = it, sourceId = series.sourceId, headers = coverHeaders) }
