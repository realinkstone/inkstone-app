package moe.boundless.ui.app.history

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import kotlinx.coroutines.delay
import moe.boundless.core.model.library.HistoryClearRange
import moe.boundless.core.model.library.HistorySortOrder
import moe.boundless.feature.history.HistoryChapterRow
import moe.boundless.feature.history.HistoryEvent
import moe.boundless.feature.history.HistoryRow
import moe.boundless.feature.history.HistoryUiState
import moe.boundless.feature.history.HistoryUndo
import moe.boundless.feature.history.RecencyBucket
import moe.boundless.ui.app.CardMenuEntry
import moe.boundless.ui.app.LocalBackHandler
import moe.boundless.ui.app.LocalCopyText
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.LocalTitleMenu
import moe.boundless.ui.app.PosterGround
import moe.boundless.ui.app.library.CaptionMono
import moe.boundless.ui.app.library.ChapterQuestionDialog
import moe.boundless.ui.app.library.HeroRecipes
import moe.boundless.ui.app.library.MessageToast
import moe.boundless.ui.app.library.ScrollRules
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.back
import moe.boundless.ui.app.resources.history_all_sources
import moe.boundless.ui.app.resources.history_cancel
import moe.boundless.ui.app.resources.history_clear
import moe.boundless.ui.app.resources.history_clear_everything
import moe.boundless.ui.app.resources.history_clear_everything_body
import moe.boundless.ui.app.resources.history_clear_filters
import moe.boundless.ui.app.resources.history_clear_hours
import moe.boundless.ui.app.resources.history_clear_hours_body
import moe.boundless.ui.app.resources.history_clear_not_in_library
import moe.boundless.ui.app.resources.history_clear_not_in_library_body
import moe.boundless.ui.app.resources.history_clear_title
import moe.boundless.ui.app.resources.history_clear_today
import moe.boundless.ui.app.resources.history_clear_today_body
import moe.boundless.ui.app.resources.history_continue
import moe.boundless.ui.app.resources.history_copy_title
import moe.boundless.ui.app.resources.history_done
import moe.boundless.ui.app.resources.history_empty_body
import moe.boundless.ui.app.resources.history_facet_all
import moe.boundless.ui.app.resources.history_facet_comics
import moe.boundless.ui.app.resources.history_facet_downloaded
import moe.boundless.ui.app.resources.history_facet_in_library
import moe.boundless.ui.app.resources.history_facet_not_in_library
import moe.boundless.ui.app.resources.history_facet_novels
import moe.boundless.ui.app.resources.history_failed
import moe.boundless.ui.app.resources.history_group
import moe.boundless.ui.app.resources.history_group_note
import moe.boundless.ui.app.resources.history_hide_chapters
import moe.boundless.ui.app.resources.history_in_library
import moe.boundless.ui.app.resources.history_last_month
import moe.boundless.ui.app.resources.history_last_read
import moe.boundless.ui.app.resources.history_last_week
import moe.boundless.ui.app.resources.history_loading
import moe.boundless.ui.app.resources.history_month_1
import moe.boundless.ui.app.resources.history_month_10
import moe.boundless.ui.app.resources.history_month_11
import moe.boundless.ui.app.resources.history_month_12
import moe.boundless.ui.app.resources.history_month_2
import moe.boundless.ui.app.resources.history_month_3
import moe.boundless.ui.app.resources.history_month_4
import moe.boundless.ui.app.resources.history_month_5
import moe.boundless.ui.app.resources.history_month_6
import moe.boundless.ui.app.resources.history_month_7
import moe.boundless.ui.app.resources.history_month_8
import moe.boundless.ui.app.resources.history_month_9
import moe.boundless.ui.app.resources.history_more_chapters
import moe.boundless.ui.app.resources.history_no_matches
import moe.boundless.ui.app.resources.history_offline
import moe.boundless.ui.app.resources.history_offline_note
import moe.boundless.ui.app.resources.history_open_title
import moe.boundless.ui.app.resources.history_options
import moe.boundless.ui.app.resources.history_options_description
import moe.boundless.ui.app.resources.history_remove
import moe.boundless.ui.app.resources.history_remove_chapter
import moe.boundless.ui.app.resources.history_remove_title
import moe.boundless.ui.app.resources.history_removed
import moe.boundless.ui.app.resources.history_retry
import moe.boundless.ui.app.resources.history_search
import moe.boundless.ui.app.resources.history_search_close
import moe.boundless.ui.app.resources.history_search_placeholder
import moe.boundless.ui.app.resources.history_section_clear
import moe.boundless.ui.app.resources.history_section_offline
import moe.boundless.ui.app.resources.history_section_sources
import moe.boundless.ui.app.resources.history_section_view
import moe.boundless.ui.app.resources.history_sort_az
import moe.boundless.ui.app.resources.history_sort_last
import moe.boundless.ui.app.resources.history_sort_oldest
import moe.boundless.ui.app.resources.history_sort_progress
import moe.boundless.ui.app.resources.history_sort_za
import moe.boundless.ui.app.resources.history_subtitle
import moe.boundless.ui.app.resources.history_this_month
import moe.boundless.ui.app.resources.history_this_week
import moe.boundless.ui.app.resources.history_title
import moe.boundless.ui.app.resources.history_today
import moe.boundless.ui.app.resources.history_undo
import moe.boundless.ui.app.resources.history_yesterday
import moe.boundless.ui.app.wide.WIDE_ROW_MAX_DP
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
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintMarkButton
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintNumeral
import moe.boundless.ui.mint.MintOptionRow
import moe.boundless.ui.mint.MintProgressBar
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.MonoTabs
import moe.boundless.ui.mint.fadeUp
import moe.boundless.ui.mint.rememberEntrances
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val ActionInset = 6.dp
private val CoverShape = RoundedCornerShape(4.dp)
private const val COVER_WIDTH_DP = 64
private const val FEATURE_HEIGHT_DP = 400
private const val CONTENT_MAX_DP = 760
private const val TITLE_FADE_MS = 180
private const val UNDO_MS = 5_000L

/** Test tags of the History page. */
public object HistoryTags {
    public const val SCREEN: String = "history_screen"
    public const val LIST: String = "history_list"
    public const val LOADING: String = "history_loading"
    public const val EMPTY: String = "history_empty"
    public const val NO_MATCHES: String = "history_no_matches"
    public const val FAILED: String = "history_failed"
    public const val SEARCH_BUTTON: String = "history_search_button"
    public const val SEARCH_FIELD: String = "history_search_field"
    public const val OPTIONS_BUTTON: String = "history_options_button"
    public const val FEATURE: String = "history_feature"
    public const val CONTINUE: String = "history_continue"
    public const val UNDO: String = "history_undo"
    public const val CLEAR_CONFIRM: String = "history_clear_confirm"

    public fun row(key: String): String = "history_row_$key"

    public fun facet(name: String): String = "history_facet_$name"
}

/**
 * The History tab in the Mint look, the same on every platform. The title read last stands as a poster with how far it was read in
 * large figures and Continue; the rest follow by day or month as covers with their chapter and a share read. One strip of facets
 * narrows the list, Search finds a title or chapter, and Options holds the order, the date headings, the offline start and clearing.
 * [onBack] is given when the page is pushed over the shell. [contentPadding] carries the insets. [animate] turns motion off.
 */
@Composable
public fun HistoryScreen(
    state: HistoryUiState,
    onEvent: (HistoryEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
    listState: LazyListState = rememberLazyListState(),
) {
    var searchOpen by rememberSaveable { mutableStateOf(state.search.isNotEmpty()) }
    var optionsOpen by rememberSaveable { mutableStateOf(false) }
    var clearAsked by remember { mutableStateOf<HistoryClearRange?>(null) }
    val direction = LocalLayoutDirection.current
    val bottomInset = contentPadding.calculateBottomPadding()
    val body = HistoryRules.bodyOf(state)
    val headlineGonePx = with(LocalDensity.current) { HeroRecipes.HEADLINE_GONE_DP.dp.toPx() }
    val compact = LocalCompactTops.current
    val titleShown by remember(listState, body, headlineGonePx, compact) {
        derivedStateOf {
            compact ||
                ScrollRules.titleShown(
                    body == HistoryBody.List || body == HistoryBody.Empty,
                    listState.firstVisibleItemIndex,
                    listState.firstVisibleItemScrollOffset,
                    headlineGonePx,
                )
        }
    }
    val closeSearch = {
        searchOpen = false
        if (state.search.isNotEmpty()) onEvent(HistoryEvent.Search(""))
    }
    LocalBackHandler.current(searchOpen, closeSearch)
    val desktop = LocalMintDesktop.current
    BoxWithConstraints(
        modifier.fillMaxSize().background(MintColors.Page).testTag(HistoryTags.SCREEN),
        contentAlignment = Alignment.TopCenter,
    ) {
        val columns = wideColumns(maxWidth, desktop)
        val wide = columns > 1
        Column(
            Modifier
                .then(if (wide) Modifier else Modifier.widthIn(max = CONTENT_MAX_DP.dp))
                .fillMaxSize()
                .padding(
                    start = contentPadding.calculateStartPadding(direction),
                    end = contentPadding.calculateEndPadding(direction),
                    top = contentPadding.calculateTopPadding(),
                ),
        ) {
            val side = Modifier.widePadding(wide)
            Column(side) {
                HistoryBar(onBack, titleShown || searchOpen, { searchOpen = true }, { optionsOpen = true })
                if (searchOpen) SearchRow(state.search, { onEvent(HistoryEvent.Search(it)) }, closeSearch)
            }
            if (body == HistoryBody.List) {
                HistoryList(
                    state,
                    onEvent,
                    listState,
                    bottomInset,
                    animate,
                    showHeadline = !searchOpen,
                    columns = columns,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Box(Modifier.weight(1f).then(side)) {
                    when (body) {
                        HistoryBody.Loading -> {
                            Centred(
                                Modifier.testTag(HistoryTags.LOADING),
                            ) { MonoLabel(stringResource(Res.string.history_loading)) }
                        }

                        HistoryBody.Failed -> {
                            Failed(onRetry = { onEvent(HistoryEvent.Retry) })
                        }

                        HistoryBody.Empty -> {
                            Empty(animate)
                        }

                        else -> {
                            NoMatches(state, onEvent, searchOpen)
                        }
                    }
                }
            }
        }
        val toastPlace = Modifier.align(Alignment.BottomCenter).padding(horizontal = 18.dp, vertical = 16.dp).padding(bottom = bottomInset)
        UndoToast(state.undo, onEvent, toastPlace)
        MessageToast(state.message, { id -> onEvent(HistoryEvent.MessageShown(id)) }, animate, toastPlace)
    }
    if (optionsOpen) {
        OptionsSheet(state, onEvent, onClear = { clearAsked = it }, onDismiss = { optionsOpen = false }, animate = animate)
    }
    clearAsked?.let { range ->
        ClearDialog(
            range = range,
            onClear = {
                clearAsked = null
                optionsOpen = false
                onEvent(HistoryEvent.Clear(range))
            },
            onDismiss = { clearAsked = null },
            animate = animate,
        )
    }
    state.chapterChoices?.let { choices ->
        ChapterQuestionDialog(
            choices = choices,
            onChoose = { onEvent(HistoryEvent.ChooseChapter(it)) },
            onDismiss = { onEvent(HistoryEvent.DismissChapterChoices) },
            animate = animate,
        )
    }
}

@Composable
private fun HistoryBar(
    onBack: (() -> Unit)?,
    titleShown: Boolean,
    onSearch: () -> Unit,
    onOptions: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(MintMetrics.BarHeight).padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter - ActionInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            MintMarkButton(stringResource(Res.string.back), onBack, contentAlignment = Alignment.CenterStart) {
                Arrow(MintColors.Bone, Modifier.size(14.dp).rotate(180f))
            }
        }
        val fade by animateFloatAsState(if (titleShown) 1f else 0f, tween(TITLE_FADE_MS), label = "historyBarTitle")
        Box(Modifier.weight(1f).graphicsLayer { alpha = fade }.then(if (titleShown) Modifier else Modifier.clearAndSetSemantics {})) {
            MonoLabel(stringResource(Res.string.history_title), Modifier.semantics { heading() }, MintColors.Bone)
        }
        MintTextAction(stringResource(Res.string.history_search), onSearch, Modifier.testTag(HistoryTags.SEARCH_BUTTON))
        MintTextAction(
            stringResource(Res.string.history_options),
            onOptions,
            Modifier.testTag(HistoryTags.OPTIONS_BUTTON),
            description = stringResource(Res.string.history_options_description),
        )
    }
}

@Composable
private fun SearchRow(
    text: String,
    onText: (String) -> Unit,
    onClose: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter - ActionInset, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MintTextField(
            value = text,
            onValueChange = onText,
            modifier = Modifier.weight(1f),
            placeholder = stringResource(Res.string.history_search_placeholder),
            fieldModifier = Modifier.testTag(HistoryTags.SEARCH_FIELD),
        )
        MintTextAction(stringResource(Res.string.history_search_close), onClose, tone = MintTone.Dim)
    }
}

@Composable
private fun Headline(
    count: Int,
    animate: Boolean,
) {
    // Compact: the name is the bar's alone; the count line stays, since the bar does not say it.
    val compact = LocalCompactTops.current
    Column(
        Modifier.fillMaxWidth().padding(
            start = MintMetrics.Gutter,
            end = MintMetrics.Gutter,
            top = 4.dp,
            bottom = if (compact) 10.dp else 18.dp,
        ),
    ) {
        if (!compact) {
            FittedHeadline(
                stringResource(Res.string.history_title),
                Modifier.fillMaxWidth(),
                largest = HeroRecipes.HEADLINE_LARGEST_SP.sp,
                animate = animate,
            )
        }
        if (count > 0) {
            MonoLabel(
                pluralStringResource(Res.plurals.history_subtitle, count, count),
                Modifier.padding(top = if (compact) 4.dp else 12.dp),
            )
        }
    }
}

@Composable
private fun Centred(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun Failed(onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = MintMetrics.Gutter).testTag(HistoryTags.FAILED),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
    ) {
        BasicText(stringResource(Res.string.history_failed), style = MintType.body(LocalMintFonts.current))
        MintButton(stringResource(Res.string.history_retry), onRetry)
    }
}

@Composable
private fun Empty(animate: Boolean) {
    Column(Modifier.fillMaxSize().testTag(HistoryTags.EMPTY)) {
        Headline(0, animate)
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = MintMetrics.Gutter),
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        ) {
            MintNumeral("00", Modifier.clearAndSetSemantics {}, size = 120.sp, color = MintColors.Dim)
            BasicText(
                stringResource(Res.string.history_empty_body),
                Modifier.widthIn(max = 560.dp),
                style = MintType.body(LocalMintFonts.current),
            )
        }
    }
}

@Composable
private fun NoMatches(
    state: HistoryUiState,
    onEvent: (HistoryEvent) -> Unit,
    searching: Boolean,
) {
    Column(Modifier.fillMaxSize().testTag(HistoryTags.NO_MATCHES)) {
        if (!searching) Facets(state, onEvent)
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = MintMetrics.Gutter),
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        ) {
            BasicText(stringResource(Res.string.history_no_matches), style = MintType.body(LocalMintFonts.current))
            MintButton(stringResource(Res.string.history_clear_filters), { onEvent(HistoryEvent.ClearFilters) })
        }
    }
}

/** The facet strip, and under it the sources when History holds more than one. */
@Composable
private fun Facets(
    state: HistoryUiState,
    onEvent: (HistoryEvent) -> Unit,
) {
    val words =
        mapOf(
            HistoryFacet.All to stringResource(Res.string.history_facet_all),
            HistoryFacet.InLibrary to stringResource(Res.string.history_facet_in_library),
            HistoryFacet.NotSaved to stringResource(Res.string.history_facet_not_in_library),
            HistoryFacet.Downloaded to stringResource(Res.string.history_facet_downloaded),
            HistoryFacet.Comics to stringResource(Res.string.history_facet_comics),
            HistoryFacet.Novels to stringResource(Res.string.history_facet_novels),
        )
    Column(Modifier.fillMaxWidth().padding(horizontal = MintMetrics.Gutter).padding(bottom = 8.dp)) {
        MonoTabs(
            options = HistoryRules.facetsShown(state),
            selected = HistoryRules.facetOf(state.filters),
            label = { facet -> HistoryRules.countOf(facet, state)?.let { "${words.getValue(facet)} $it" } ?: words.getValue(facet) },
            onSelect = { facet -> HistoryRules.eventsFor(facet, state.filters).forEach(onEvent) },
            scrollable = true,
            tabModifier = { Modifier.testTag(HistoryTags.facet(it.name)) },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryList(
    state: HistoryUiState,
    onEvent: (HistoryEvent) -> Unit,
    listState: LazyListState,
    bottomInset: Dp,
    animate: Boolean,
    showHeadline: Boolean,
    columns: Int,
    modifier: Modifier,
) {
    val entrances = rememberEntrances()
    val feature = if (showHeadline) HistoryRules.featureOf(state) else null
    val side = Modifier.widePadding(columns > 1)
    LazyColumn(
        modifier.fillMaxSize().testTag(HistoryTags.LIST),
        state = listState,
        contentPadding = PaddingValues(bottom = bottomInset + 24.dp),
    ) {
        if (showHeadline) {
            item(key = "headline", contentType = "headline") { Box(side) { Headline(state.titleCount, animate) } }
            item(key = "facets", contentType = "facets") { Box(side) { Facets(state, onEvent) } }
        }
        if (feature != null) {
            item(
                key = "feature:${feature.key}",
                contentType = "feature",
            ) { Feature(feature, onEvent, entrances, animate, wide = columns > 1) }
        }
        var place = 0
        state.sections.forEachIndexed { index, section ->
            val rows = section.rows.filter { it.key != feature?.key }
            if (rows.isEmpty()) return@forEachIndexed
            val bucket = section.bucket
            if (bucket != null) {
                stickyHeader(key = "bucket:$index", contentType = "header") { Box(side) { BucketHeader(bucket, rows.size) } }
            }
            if (columns > 1) {
                val lines = rows.chunked(columns)
                val first = place
                place += rows.size
                itemsIndexed(lines, key = { _, line -> line.first().key }, contentType = { _, _ -> "line" }) { at, line ->
                    WideCells(columns, line.size, side) { cell ->
                        HistoryRowView(line[cell], onEvent, entrances, first + at * columns + cell, animate)
                    }
                }
            } else {
                items(rows, key = { it.key }, contentType = { "row" }) { row ->
                    HistoryRowView(row, onEvent, entrances, place++, animate)
                }
            }
        }
    }
}

@Composable
private fun bucketWords(bucket: RecencyBucket): String =
    when (bucket) {
        RecencyBucket.Today -> {
            stringResource(Res.string.history_today)
        }

        RecencyBucket.Yesterday -> {
            stringResource(Res.string.history_yesterday)
        }

        RecencyBucket.ThisWeek -> {
            stringResource(Res.string.history_this_week)
        }

        RecencyBucket.LastWeek -> {
            stringResource(Res.string.history_last_week)
        }

        RecencyBucket.ThisMonth -> {
            stringResource(Res.string.history_this_month)
        }

        RecencyBucket.LastMonth -> {
            stringResource(Res.string.history_last_month)
        }

        is RecencyBucket.Month -> {
            val name = stringResource(MONTHS[(bucket.month - 1).coerceIn(0, 11)])
            if (bucket.showYear) "$name ${bucket.year}" else name
        }
    }

private val MONTHS =
    listOf(
        Res.string.history_month_1,
        Res.string.history_month_2,
        Res.string.history_month_3,
        Res.string.history_month_4,
        Res.string.history_month_5,
        Res.string.history_month_6,
        Res.string.history_month_7,
        Res.string.history_month_8,
        Res.string.history_month_9,
        Res.string.history_month_10,
        Res.string.history_month_11,
        Res.string.history_month_12,
    )

/** A day or month of the list: how many titles it holds in large figures, then its name. It stays pinned while its titles scroll. */
@Composable
private fun BucketHeader(
    bucket: RecencyBucket,
    count: Int,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(
                MintColors.Page,
            ).padding(start = MintMetrics.Gutter, end = MintMetrics.Gutter, top = 22.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        MintNumeral(count.toString().padStart(2, '0'), size = 40.sp, color = MintColors.Dim)
        MonoLabel(bucketWords(bucket), Modifier.padding(bottom = 3.dp).semantics { heading() }, MintColors.Bone)
    }
}

/** What a title offers on a long press or right click. */
@Composable
private fun RowMenu(
    row: HistoryRow,
    onEvent: (HistoryEvent) -> Unit,
    content: @Composable () -> Unit,
) {
    val wrap = LocalTitleMenu.current
    val open = stringResource(Res.string.history_open_title)
    val removeChapter = stringResource(Res.string.history_remove_chapter)
    val removeTitle = stringResource(Res.string.history_remove_title)
    val copyWord = stringResource(Res.string.history_copy_title)
    val copy = LocalCopyText.current
    wrap(
        {
            listOfNotNull(
                CardMenuEntry(open) { onEvent(HistoryEvent.OpenSeries(row.key)) },
                copy?.let { CardMenuEntry(copyWord) { it(row.title) } },
                CardMenuEntry(removeChapter) { onEvent(HistoryEvent.RemoveChapter(row.key, row.chapterId)) },
                CardMenuEntry(removeTitle) { onEvent(HistoryEvent.RemoveTitle(row.key)) },
            )
        },
        content,
    )
}

/** The title read last as a poster: its name and chapter over the cover, how far it was read in the accent, and Continue. */
@Composable
private fun Feature(
    row: HistoryRow,
    onEvent: (HistoryEvent) -> Unit,
    entrances: Entrances,
    animate: Boolean,
    wide: Boolean = false,
) {
    val fonts = LocalMintFonts.current
    val accent = LocalMintAccent.current
    val percent = HistoryRules.percent(row.progressPermille)
    RowMenu(row, onEvent) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(FEATURE_HEIGHT_DP.dp)
                .padding(top = 6.dp)
                .fadeUp(entrances, row.key, index = 0, animate = animate)
                .testTag(HistoryTags.FEATURE)
                .clickable { onEvent(HistoryEvent.OpenSeries(row.key)) },
        ) {
            PosterGround(ref = row.cover, blurred = row.coverBlurred, modifier = Modifier.fillMaxSize())
            Column(
                Modifier
                    .align(
                        Alignment.BottomStart,
                    ).widthIn(max = if (wide) (WIDE_ROW_MAX_DP + 60).dp else Dp.Infinity)
                    .fillMaxWidth()
                    .padding(
                        start = if (wide) MintMetrics.Gutter + WideSide else MintMetrics.Gutter,
                        end = MintMetrics.Gutter,
                        bottom = 24.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        AccentDot()
                        MonoLabel(
                            "${stringResource(Res.string.history_last_read)} · ${row.sourceLabel}",
                            Modifier.weight(1f, fill = false),
                            MintColors.Bone,
                        )
                    }
                    BasicText(
                        row.title,
                        Modifier.padding(top = 8.dp),
                        style = MintType.figure(fonts).copy(fontSize = 30.sp, lineHeight = 32.sp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CaptionMono(row.chapterLabel, Modifier.weight(1f).padding(bottom = 6.dp), MintColors.Bone)
                    MintNumeral("$percent%", size = 48.sp, color = accent)
                }
                MintProgressBar(row.progressPermille / 1000f, Modifier.fillMaxWidth())
                MintButton(
                    stringResource(Res.string.history_continue),
                    { onEvent(HistoryEvent.Resume(row.key)) },
                    Modifier.testTag(HistoryTags.CONTINUE),
                )
            }
        }
    }
}

/**
 * One title: its cover, its name, the chapter last opened and how much of it was read, a thin bar under it, and the other chapters
 * behind a word that opens them. A tap reads on from the saved place; the cover opens the title's page.
 */
@Composable
private fun HistoryRowView(
    row: HistoryRow,
    onEvent: (HistoryEvent) -> Unit,
    entrances: Entrances,
    place: Int,
    animate: Boolean,
) {
    val cover = LocalCover.current
    val fonts = LocalMintFonts.current
    val percent = HistoryRules.percent(row.progressPermille)
    val inLibrary = stringResource(Res.string.history_in_library)
    RowMenu(row, onEvent) {
        Column(Modifier.fillMaxWidth().fadeUp(entrances, row.key, index = place + 1, animate = animate).testTag(HistoryTags.row(row.key))) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        onEvent(
                            HistoryEvent.Open(row.key),
                        )
                    }.padding(horizontal = MintMetrics.Gutter, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .width(COVER_WIDTH_DP.dp)
                        .aspectRatio(2f / 3f)
                        .clip(CoverShape)
                        .background(MintColors.Surface)
                        .clickable {
                            onEvent(
                                if (row.coverBlurred) HistoryEvent.RevealCover(row.key) else HistoryEvent.OpenSeries(row.key),
                            )
                        },
                ) { cover(row.cover, row.coverBlurred, Modifier.fillMaxSize()) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        if (row.inLibrary) AccentDot(Modifier.semantics { contentDescription = inLibrary })
                        BasicText(
                            row.title,
                            Modifier.weight(1f, fill = false),
                            style = MintType.title(fonts).copy(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.ExtraBold),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    CaptionMono(row.chapterLabel, color = MintColors.Bone)
                    CaptionMono(row.sourceLabel)
                }
                MintNumeral("$percent%", size = 26.sp, color = if (percent >= 100) MintColors.Dim else MintColors.Bone)
            }
            MintProgressBar(
                row.progressPermille / 1000f,
                Modifier.fillMaxWidth().padding(
                    start =
                        MintMetrics.Gutter + COVER_WIDTH_DP.dp + 16.dp,
                    end = MintMetrics.Gutter,
                ),
            )
            if (row.otherChapterCount > 0) {
                MintTextAction(
                    if (row.expanded) {
                        stringResource(Res.string.history_hide_chapters)
                    } else {
                        pluralStringResource(Res.plurals.history_more_chapters, row.otherChapterCount, row.otherChapterCount)
                    },
                    { onEvent(HistoryEvent.ToggleExpanded(row.key)) },
                    Modifier.padding(start = MintMetrics.Gutter + COVER_WIDTH_DP.dp + 16.dp - ActionInset, top = 4.dp),
                    tone = MintTone.Dim,
                )
            }
            if (row.expanded) {
                row.otherChapters.forEach { chapter -> ChapterLine(row.key, chapter, onEvent) }
            }
            Hairline(Modifier.padding(start = MintMetrics.Gutter, top = 10.dp))
        }
    }
}

@Composable
private fun ChapterLine(
    key: String,
    chapter: HistoryChapterRow,
    onEvent: (HistoryEvent) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onEvent(HistoryEvent.OpenChapter(key, chapter.chapterId)) }
            .padding(start = MintMetrics.Gutter + COVER_WIDTH_DP.dp + 16.dp, end = MintMetrics.Gutter - ActionInset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CaptionMono(chapter.chapterLabel, Modifier.weight(1f), MintColors.Bone)
        CaptionMono("${HistoryRules.percent(chapter.progressPermille)}%")
        MintTextAction(stringResource(Res.string.history_remove), {
            onEvent(HistoryEvent.RemoveChapter(key, chapter.chapterId))
        }, tone = MintTone.Dim)
    }
}

/** The Undo of the last removal: a dark pill at the foot with how much went and Undo, gone after five seconds. */
@Composable
private fun UndoToast(
    undo: HistoryUndo?,
    onEvent: (HistoryEvent) -> Unit,
    modifier: Modifier,
) {
    val current by rememberUpdatedState(undo)
    LaunchedEffect(undo?.id) {
        val id = undo?.id ?: return@LaunchedEffect
        delay(UNDO_MS)
        if (current?.id == id) onEvent(HistoryEvent.UndoDismissed(id))
    }
    AnimatedVisibility(undo != null, modifier, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
        val shown = remember(undo?.id) { undo } ?: return@AnimatedVisibility
        val shape = RoundedCornerShape(26.dp)
        Row(
            Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .clip(shape)
                .background(MintColors.Raised)
                .border(MintMetrics.Hairline, MintColors.Line, shape)
                .padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
                .testTag(HistoryTags.UNDO),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MonoLabel(
                pluralStringResource(Res.plurals.history_removed, shown.removedRows, shown.removedRows),
                Modifier.weight(1f),
                MintColors.Bone,
            )
            MintTextAction(stringResource(Res.string.history_undo), { onEvent(HistoryEvent.UndoRemoval(shown.id)) }, tone = MintTone.Accent)
        }
    }
}

/**
 * Options, in the order a person reaches for them: how the list is laid out, what happens with no connection, and clearing last,
 * each its own section under a caps eyebrow.
 */
@Composable
private fun OptionsSheet(
    state: HistoryUiState,
    onEvent: (HistoryEvent) -> Unit,
    onClear: (HistoryClearRange) -> Unit,
    onDismiss: () -> Unit,
    animate: Boolean,
) {
    val sorts =
        listOf(
            HistorySortOrder.LastRead to Res.string.history_sort_last,
            HistorySortOrder.OldestRead to Res.string.history_sort_oldest,
            HistorySortOrder.TitleAscending to Res.string.history_sort_az,
            HistorySortOrder.TitleDescending to Res.string.history_sort_za,
            HistorySortOrder.Progress to Res.string.history_sort_progress,
        )
    MintSheet(
        onDismiss,
        title = stringResource(Res.string.history_options),
        doneLabel = stringResource(Res.string.history_done),
        animate = animate,
    ) {
        Eyebrow(stringResource(Res.string.history_section_view))
        sorts.forEach { (order, words) ->
            MintOptionRow(stringResource(words), state.sortOrder == order, { onEvent(HistoryEvent.SetSortOrder(order)) })
        }
        MintToggleRow(
            stringResource(Res.string.history_group),
            state.groupByDate,
            { onEvent(HistoryEvent.SetGroupByDate(it)) },
            note = stringResource(Res.string.history_group_note),
        )
        if (state.sourcePills.size > 1) {
            Eyebrow(stringResource(Res.string.history_section_sources))
            val chosen = state.filters.sourceIds.singleOrNull()
            MintOptionRow(stringResource(Res.string.history_all_sources), chosen == null && state.filters.sourceIds.isEmpty(), {
                HistoryRules.sourceEvents(null, state.filters.sourceIds).forEach(onEvent)
            })
            state.sourcePills.forEach { pill ->
                MintOptionRow(pill.label, chosen == pill.sourceId, {
                    HistoryRules.sourceEvents(pill.sourceId, state.filters.sourceIds).forEach(onEvent)
                }, trailing = pill.titleCount.toString())
            }
        }
        Eyebrow(stringResource(Res.string.history_section_offline))
        MintToggleRow(
            stringResource(Res.string.history_offline),
            state.openDownloadedWhenOffline,
            { onEvent(HistoryEvent.SetOpenDownloadedWhenOffline(it)) },
            note = stringResource(Res.string.history_offline_note),
        )
        Eyebrow(stringResource(Res.string.history_section_clear))
        MintActionRow(stringResource(Res.string.history_clear_hours), { onClear(HistoryClearRange.Last2Hours) })
        MintActionRow(stringResource(Res.string.history_clear_today), { onClear(HistoryClearRange.Today) })
        MintActionRow(stringResource(Res.string.history_clear_not_in_library), { onClear(HistoryClearRange.NotInLibrary) })
        MintActionRow(stringResource(Res.string.history_clear_everything), { onClear(HistoryClearRange.Everything) })
    }
}

@Composable
private fun Eyebrow(text: String) {
    MonoLabel(text, Modifier.padding(top = 22.dp, bottom = 6.dp), LocalMintAccent.current)
}

@Composable
private fun ClearDialog(
    range: HistoryClearRange,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
    animate: Boolean,
) {
    val body =
        when (range) {
            HistoryClearRange.Last2Hours -> Res.string.history_clear_hours_body
            HistoryClearRange.Today -> Res.string.history_clear_today_body
            HistoryClearRange.NotInLibrary -> Res.string.history_clear_not_in_library_body
            HistoryClearRange.Everything -> Res.string.history_clear_everything_body
        }
    MintDialog(
        title = stringResource(Res.string.history_clear_title),
        onDismiss = onDismiss,
        message = stringResource(body),
        animate = animate,
        actions = {
            MintTextAction(stringResource(Res.string.history_cancel), onDismiss, tone = MintTone.Dim)
            MintTextAction(
                stringResource(Res.string.history_clear),
                onClear,
                Modifier.testTag(HistoryTags.CLEAR_CONFIRM),
                tone = MintTone.Accent,
            )
        },
    )
}
