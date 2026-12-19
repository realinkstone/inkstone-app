package moe.boundless.desktop.ui.browse

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import moe.boundless.core.common.ScreenError
import moe.boundless.core.model.design.TextRole
import moe.boundless.desktop.ui.TextAction
import moe.boundless.desktop.ui.common.FitGrid
import moe.boundless.desktop.ui.common.GridScrollbar
import moe.boundless.feature.browse.TitleCard
import moe.boundless.kmp.ui.panel.GlassTile
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.panel

private val FOOTER_MARK = 32.dp

/** The test tags of the two scrolling bodies of a source, so a test can scroll them. */
internal object BrowseTags {
    const val GRID = "browse_grid"
    const val SECTIONS = "browse_sections"
    const val SKELETON = "browse_skeleton"

    /** The tag of the cover cell of the title with [mangaId], in a grid or on a shelf. */
    fun cell(mangaId: String): String = "browse_cell_$mangaId"
}

private val GRID_BOTTOM = 24.dp
private val FOOTER_END = 12.dp

/** The space between the tiles of a row: the Covers layout packs them closer, and the footer's placeholders follow suit. */
private fun BrowseViewMode.gapAcross(): Dp = if (this == BrowseViewMode.Covers) 6.dp else Dimens.gridGapAcross

/** What the grid shows at one moment: the index of the last item on screen, how many covers the state holds, and the columns. */
internal data class GridWindow(
    val lastVisibleIndex: Int,
    val itemCount: Int,
    val columns: Int = 1,
)

/** The tiles in the first row of what is on screen: the grid's column count, read from where its cells were put. */
internal fun columnsOf(
    state: LazyGridState,
    tiles: Int,
): Int {
    val visible = state.layoutInfo.visibleItemsInfo.filter { it.index < tiles }
    val first = visible.firstOrNull() ?: return 1
    return maxOf(1, visible.count { it.offset.y == first.offset.y })
}

private val SPRING_PLACEMENT = spring<IntOffset>(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)

/**
 * The cover grid of a source: lazy, keyed by the title id, the footer as one full width item and a thin scrollbar. Columns come
 * from the shared rule, so the same window gives the same columns as on the other platforms, scaled by the reader's grid size and
 * the density the reader chose for this source. A change of layout, density or window width moves the cells with a short spring.
 * The grid asks for the next page through [onLoadMore] a few rows before its end, and also when the first page does not fill the
 * window: both numbers are watched, so a page that added little still leads to another question.
 *
 * The grid is one keyboard stop: the arrows move a ring over the tiles, Enter opens one, Space previews it, A adds it to the library.
 */
@Composable
internal fun TitleGrid(
    items: List<TitleCard>,
    footer: GridFooter,
    context: CoverContext,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    look: BrowseViewSetting = BrowseViewSetting(),
) {
    val count by rememberUpdatedState(items.size)
    val ask by rememberUpdatedState(onLoadMore)
    val rows = look.mode.isRows
    LaunchedEffect(state) {
        snapshotFlow {
            GridWindow(
                state.layoutInfo.visibleItemsInfo
                    .lastOrNull()
                    ?.index ?: -1,
                count,
                columnsOf(state, count),
            )
        }.distinctUntilChanged()
            .filter { BrowseViewRules.nearEnd(it.lastVisibleIndex, it.itemCount, it.columns) }
            .collect { ask() }
    }
    val spec = remember(look, context.marks.gridScale) { BrowseViewRules.fitSpec(look, context.marks.gridScale) }
    val gapAcross = look.mode.gapAcross()
    val gapDown =
        if (rows) {
            2.dp
        } else if (look.mode == BrowseViewMode.Covers) {
            6.dp
        } else {
            Dimens.gridGapDown
        }

    val focus = remember { FocusRequester() }
    var cursor by remember { mutableIntStateOf(-1) }
    var preview by remember { mutableStateOf(false) }
    var hasFocus by remember { mutableStateOf(false) }
    val currentItems by rememberUpdatedState(items)
    val scope = rememberCoroutineScope()
    LaunchedEffect(cursor) { if (cursor in items.indices) keepInView(state, cursor) }

    Box(modifier.fillMaxSize()) {
        FitGrid(
            spec = spec,
            state = state,
            modifier =
                Modifier
                    .fillMaxSize()
                    .softScrollEdges(state)
                    .testTag(BrowseTags.GRID)
                    .focusRequester(focus)
                    .onFocusChanged { hasFocus = it.hasFocus }
                    .onKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown || event.isCtrlPressed || event.isAltPressed) return@onKeyEvent false
                        val list = currentItems
                        val arrow =
                            when (event.key) {
                                Key.DirectionLeft -> Arrow.Left
                                Key.DirectionRight -> Arrow.Right
                                Key.DirectionUp -> Arrow.Up
                                Key.DirectionDown -> Arrow.Down
                                else -> null
                            }
                        when {
                            list.isEmpty() -> {
                                false
                            }

                            arrow != null -> {
                                val columns = columnsOf(state, list.size)
                                cursor =
                                    if (cursor !in list.indices) {
                                        state.firstVisibleItemIndex.coerceIn(list.indices)
                                    } else {
                                        BrowseViewRules.move(cursor, arrow, columns, list.size)
                                    }
                                true
                            }

                            cursor !in list.indices -> {
                                false
                            }

                            event.key == Key.Enter || event.key == Key.NumPadEnter -> {
                                context.onTap(list[cursor])
                                true
                            }

                            event.key == Key.Spacebar -> {
                                preview = !preview
                                true
                            }

                            event.key == Key.A -> {
                                context.quickToggle(list[cursor])
                                true
                            }

                            event.key == Key.Escape && preview -> {
                                preview = false
                                true
                            }

                            else -> {
                                false
                            }
                        }
                    }.focusable(),
            contentPadding = PaddingValues(top = 4.dp, bottom = GRID_BOTTOM, end = 12.dp),
            gapAcross = gapAcross,
            gapDown = gapDown,
        ) {
            itemsIndexed(items, key = { _, card -> card.mangaId }, contentType = { _, _ -> TITLE_CONTENT_TYPE }) { index, card ->
                BrowseTile(
                    card = card,
                    context = context,
                    mode = look.mode,
                    focused = hasFocus && cursor == index,
                    previewing = hasFocus && preview && cursor == index,
                    onPicked = {
                        cursor = index
                        preview = false
                        scope.launch { runCatching { focus.requestFocus() } }
                    },
                    modifier =
                        Modifier
                            .animateItem(fadeInSpec = null, placementSpec = SPRING_PLACEMENT, fadeOutSpec = null)
                            .appearOnFirstShow(card.mangaId, index),
                )
            }
            if (footer != GridFooter.None) {
                item(key = FOOTER_KEY, span = { GridItemSpan(maxLineSpan) }, contentType = FOOTER_CONTENT_TYPE) {
                    GridFooterContent(footer, look, context.marks.gridScale, onRetry)
                }
            }
        }
        GridScrollbar(state, Modifier.align(Alignment.CenterEnd))
        UndoToastHost(context.toast)
    }
}

/** Brings tile [index] fully into view with a short glide, and does nothing for one that already is. */
private suspend fun keepInView(
    state: LazyGridState,
    index: Int,
) {
    val info = state.layoutInfo
    val tile = info.visibleItemsInfo.firstOrNull { it.index == index }
    if (tile == null) {
        state.animateScrollToItem(index)
        return
    }
    val top = tile.offset.y
    val bottom = top + tile.size.height
    val viewport = info.viewportEndOffset - info.viewportStartOffset
    val margin = 12
    when {
        top < 0 -> state.animateScrollBy((top - margin).toFloat())
        bottom > viewport -> state.animateScrollBy((bottom - viewport + margin).toFloat())
    }
}

@Composable
private fun GridFooterContent(
    footer: GridFooter,
    look: BrowseViewSetting,
    gridScale: Float,
    onRetry: () -> Unit,
) {
    when (footer) {
        GridFooter.None -> {}

        GridFooter.Loading -> {
            FooterSkeleton(look, gridScale)
        }

        is GridFooter.Failed -> {
            FooterError(footer.error, onRetry)
        }
    }
}

/** The next page on its way: a row of covers shimmering where the new titles will land, so the grid does not jump when they arrive. */
@Composable
private fun FooterSkeleton(
    look: BrowseViewSetting,
    gridScale: Float,
) {
    val theme = MaterialTheme.panel
    val phase = rememberShimmerPhase()
    val spec = remember(look, gridScale) { BrowseViewRules.fitSpec(look, gridScale) }
    val rows = look.mode.isRows
    val gap = look.mode.gapAcross()
    BoxWithConstraints(Modifier.fillMaxWidth().semantics { contentDescription = BrowseText.LOADING_TITLES }) {
        val columns = spec.columns(maxWidth - FOOTER_END, gap)
        Row(Modifier.fillMaxWidth().padding(end = FOOTER_END), horizontalArrangement = Arrangement.spacedBy(gap)) {
            repeat(columns) {
                if (rows) {
                    Box(Modifier.weight(1f).height(66.dp).shimmerFill(phase, theme.shapes.tile))
                } else {
                    Column(Modifier.weight(1f).padding(4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).shimmerFill(phase, theme.shapes.cover))
                        Box(Modifier.fillMaxWidth(0.7f).height(10.dp).shimmerFill(phase, theme.shapes.button))
                    }
                }
            }
        }
    }
}

/** The page that failed, under the titles that were kept: a card with the message and a Retry, in place of the next row. */
@Composable
private fun FooterError(
    error: ScreenError,
    onRetry: () -> Unit,
) {
    val theme = MaterialTheme.panel
    Box(Modifier.fillMaxWidth().padding(vertical = Dimens.spaceM).padding(end = 12.dp), contentAlignment = Alignment.Center) {
        GlassTile(Modifier.widthIn(max = 460.dp), padding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)) {
            Row(
                Modifier.semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.ErrorOutline, null, Modifier.size(FOOTER_MARK), tint = theme.textMuted)
                Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(BrowseText.PAGE_FAILED, style = theme.typography.style(TextRole.RowLabel))
                    Text(error.message, style = theme.typography.style(TextRole.RowSubtitle), maxLines = 2)
                }
                TextAction(BrowseText.RETRY, onRetry)
            }
        }
    }
}
