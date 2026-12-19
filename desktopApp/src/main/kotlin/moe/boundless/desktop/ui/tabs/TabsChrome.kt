package moe.boundless.desktop.ui.tabs

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.delay
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.design.TextRole
import moe.boundless.desktop.ui.AppSpinner
import moe.boundless.desktop.ui.Eyebrow
import moe.boundless.desktop.ui.LocalHolders
import moe.boundless.desktop.ui.PageHeader
import moe.boundless.desktop.ui.RemoteImage
import moe.boundless.desktop.ui.TextAction
import moe.boundless.desktop.ui.common.ContextMenuArea
import moe.boundless.desktop.ui.common.FitGrid
import moe.boundless.desktop.ui.common.FitLabel
import moe.boundless.desktop.ui.common.FitSpec
import moe.boundless.desktop.ui.common.GridScrollbar
import moe.boundless.desktop.ui.common.MenuEntry
import moe.boundless.desktop.ui.interactive
import moe.boundless.desktop.ui.nav.PushedPage
import moe.boundless.desktop.ui.settings.gridEdgeFade
import moe.boundless.kmp.ui.panel.GlassPane
import moe.boundless.kmp.ui.panel.GlassTile
import moe.boundless.kmp.ui.panel.glassFill
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.panel

/** The tags tests find nodes by. */
internal object TabTags {
    const val LIST = "tabs_list"
    const val STATS = "tabs_stats"
    const val SETTINGS = "tabs_settings"
    const val CHECK = "tabs_check"
    const val SETTINGS_BUTTON = "tabs_open_settings"
    const val BARS = "tabs_bars"
    const val PERIOD = "tabs_stats_period"
    const val KIND = "tabs_stats_kind"
    const val COLLECT = "tabs_stats_collect"
    const val COLLECT_OFF = "tabs_stats_collect_off"
    const val ESTIMATE = "tabs_stats_estimate"
    const val TIME_OF_DAY = "tabs_stats_time_of_day"
    const val HOURS = "tabs_stats_hours"
    const val STICKY = "tabs_sticky_header"
    const val OPTIONS_BUTTON = "tabs_updates_options_button"
    const val GROUP = "tabs_updates_group"

    fun row(key: String): String = "tabs_row_$key"
}

/** The places in the lists of these pages, kept for as long as the window lives so a page that is left and opened again finds them. */
internal class TabScroll : ViewModel() {
    val updates: LazyListState = LazyListState()
    val upcoming: LazyGridState = LazyGridState()
    val stats: ScrollState = ScrollState(0)
    val settings: ScrollState = ScrollState(0)
}

/**
 * The frame of one of these pages. As a tab it has the header of the tabs; pushed over the window it has the back button and the
 * margins of every pushed page. Either way the [actions] sit at the end of the header and [content] fills the rest.
 */
@Composable
internal fun DataPageFrame(
    title: String,
    pushed: Boolean,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    if (pushed) {
        PushedPage(title, modifier, subtitle, actions, content = content)
        return
    }
    Column(modifier.fillMaxSize().padding(horizontal = Dimens.screenGutter)) {
        Spacer(Modifier.height(TAB_TOP))
        PageHeader(title, subtitle = subtitle, actions = actions)
        Spacer(Modifier.height(TAB_GAP))
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
    }
}

private val TAB_TOP = 20.dp
private val TAB_GAP = 12.dp

/** The spinner of a page that has not read its state yet. */
@Composable
internal fun LoadingBody(modifier: Modifier = Modifier) {
    val label = TabsText.LOADING
    Box(modifier.fillMaxSize().semantics { contentDescription = label }, contentAlignment = Alignment.Center) { AppSpinner() }
}

/** The narrowest a row is drawn: a window twice this wide puts two titles on a line. */
private val ROW_SPEC = FitSpec(min = 420.dp, max = 640.dp)
private val ROW_GAP = Dimens.spaceM
private val HEADER_GAP = 14.dp
private val SCROLLBAR_ROOM = 12.dp
private val LIST_BOTTOM = 24.dp

/**
 * The lines of a page as a lazy grid: a header spans the line, a title takes a cell, and the window decides how many cells stand side
 * by side. Every line has a key and a content type, so rows are reused and scrolled by what they are. With [stickyHeaders] the header of
 * the section the first row belongs to stays pinned at the top while its rows scroll under it, and the list fades softly at its edges.
 */
@Composable
internal fun TabItemGrid(
    items: List<TabListItem>,
    grid: LazyGridState,
    modifier: Modifier = Modifier,
    stickyHeaders: Boolean = false,
    line: @Composable (TabListItem) -> Unit,
) {
    val headers = remember(items, stickyHeaders) { if (stickyHeaders) StickyTabHeaders.positions(items) else IntArray(0) }
    Box(modifier.fillMaxSize()) {
        FitGrid(
            spec = ROW_SPEC,
            state = grid,
            modifier = Modifier.fillMaxSize().gridEdgeFade(grid).testTag(TabTags.LIST),
            contentPadding = PaddingValues(top = Dimens.spaceXs, end = SCROLLBAR_ROOM, bottom = LIST_BOTTOM),
            gapAcross = ROW_GAP,
            gapDown = ROW_GAP,
        ) {
            items(
                items,
                key = { it.key },
                span = { GridItemSpan(if (it.fullWidth) maxLineSpan else 1) },
                contentType = { it.contentType },
            ) { item ->
                if (item is TabListItem.Header) {
                    Eyebrow(item.label, Modifier.padding(top = if (item.first) 0.dp else HEADER_GAP))
                } else {
                    line(item)
                }
            }
        }
        if (headers.isNotEmpty()) StickyTabHeader(grid, items, headers, Modifier.align(Alignment.TopStart))
        GridScrollbar(grid, Modifier.align(Alignment.CenterEnd))
    }
}

/** The numbers of a title row, the recipe of the Library list: 56 dp cover, and a little more air in Liquid Glass. */
private object TabRowRecipes {
    const val COVER_DP = 56
    const val PADDING_DP = 8
    const val PADDING_GLASS_DP = 10
    const val COVER_GAP_DP = 12
    const val COVER_GAP_GLASS_DP = 14
    const val TITLE_SP = 15f
    const val TITLE_GLASS_SP = 16f
    const val TITLE_GLASS_WEIGHT = 700
    const val TITLE_GLASS_TRACKING_SP = -0.2f
    const val PIN_DP = 12
    const val CHIP_SIDE_DP = 9
    const val CHIP_TOP_DP = 4
    const val CHIP_SOFT_ALPHA = 0.14f
    const val CHIP_RIM_ALPHA = 0.4f
    const val FOCUS_RING_DP = 2

    fun padding(glass: Boolean): Int = if (glass) PADDING_GLASS_DP else PADDING_DP

    fun coverGap(glass: Boolean): Int = if (glass) COVER_GAP_GLASS_DP else COVER_GAP_DP
}

/**
 * One title of a list on these pages, as a tile in the recipe of the Library list: the cover, the title with its pin, the source and
 * a detail line, and whatever [trailing] puts at the end. A click opens it, a right click opens [menu], and Delete runs [onDelete]
 * while the row has the focus. The pointer over the row washes it and shows the hand.
 */
@Composable
internal fun TabTitleRow(
    title: String,
    source: String,
    cover: ImageRef?,
    pinned: Boolean,
    detail: String?,
    onClick: () -> Unit,
    menu: () -> List<MenuEntry>,
    modifier: Modifier = Modifier,
    onDelete: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    val theme = MaterialTheme.panel
    val glass = theme.isGlass
    val shape = theme.shapes.tile
    var focused by remember { mutableStateOf(false) }
    val ring = if (focused) Modifier.border(TabRowRecipes.FOCUS_RING_DP.dp, theme.accent.tint, shape) else Modifier
    val keys =
        if (onDelete == null) {
            Modifier
        } else {
            Modifier.onKeyEvent { event ->
                (event.type == KeyEventType.KeyDown && event.key == Key.Delete).also { if (it) onDelete() }
            }
        }
    GlassTile(modifier.fillMaxWidth(), radius = PanelRadius.Tile) {
        ContextMenuArea(entries = menu) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.hasFocus }
                    .then(keys)
                    .interactive(onClick, shape)
                    .then(ring)
                    .padding(TabRowRecipes.padding(glass).dp),
                horizontalArrangement = Arrangement.spacedBy(TabRowRecipes.coverGap(glass).dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .width(TabRowRecipes.COVER_DP.dp)
                        .aspectRatio(Dimens.coverAspect)
                        .clip(theme.shapes.cover)
                        .background(theme.surfaceSolid),
                ) {
                    RemoteImage(cover, Modifier.fillMaxSize())
                }
                TitleText(title, source, pinned, detail, Modifier.weight(1f))
                trailing()
            }
        }
    }
}

@Composable
private fun TitleText(
    title: String,
    source: String,
    pinned: Boolean,
    detail: String?,
    modifier: Modifier,
) {
    val theme = MaterialTheme.panel
    val glass = theme.isGlass
    val titleStyle =
        remember(theme) {
            theme.typography.style(TextRole.RowLabel).copy(
                fontSize = (if (glass) TabRowRecipes.TITLE_GLASS_SP else TabRowRecipes.TITLE_SP).sp,
                fontWeight = if (glass) FontWeight(TabRowRecipes.TITLE_GLASS_WEIGHT) else FontWeight.Normal,
                letterSpacing = if (glass) TabRowRecipes.TITLE_GLASS_TRACKING_SP.sp else 0.sp,
                color = theme.text,
            )
        }
    val metaStyle = remember(theme) { theme.typography.style(TextRole.RowSubtitle).copy(color = theme.textMuted) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Dimens.spaceXs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (pinned) {
                Icon(
                    Icons.Filled.PushPin,
                    TabsText.PINNED,
                    Modifier.size(TabRowRecipes.PIN_DP.dp),
                    tint = theme.accent.tint,
                )
                Spacer(Modifier.width(Dimens.spaceXs))
            }
            Text(title, style = titleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (source.isNotEmpty()) Text(source, style = metaStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detail != null) Text(detail, style = metaStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * A small pill at the end of a row: the count of new chapters, or when a title is due. [tone] is the fill, or the accent when null.
 * An [emphasized] chip is filled; the other is a faint fill with a hairline of the same color.
 */
@Composable
internal fun TabChip(
    text: String,
    modifier: Modifier = Modifier,
    tone: Color? = null,
    emphasized: Boolean = true,
) {
    val theme = MaterialTheme.panel
    val style = remember(theme) { theme.typography.style(TextRole.Badge) }
    val shape = RoundedCornerShape(percent = HALF)
    val fill = tone ?: theme.accent.tint
    val box =
        when {
            emphasized && tone == null -> {
                modifier.clip(shape).background(theme.accent.brush)
            }

            emphasized -> {
                modifier.clip(shape).background(fill)
            }

            else -> {
                modifier
                    .clip(shape)
                    .background(fill.copy(alpha = TabRowRecipes.CHIP_SOFT_ALPHA))
                    .border(Dimens.dividerFlat, fill.copy(alpha = TabRowRecipes.CHIP_RIM_ALPHA), shape)
            }
        }
    Box(
        box.padding(horizontal = TabRowRecipes.CHIP_SIDE_DP.dp, vertical = TabRowRecipes.CHIP_TOP_DP.dp),
        contentAlignment = Alignment.Center,
    ) {
        FitLabel(text, style = style.copy(color = if (emphasized) theme.accent.onAccent else fill))
    }
}

private const val HALF = 50

/** What a row sends to the page: the title to open, and the title to put on the clipboard. Built once so no row makes its own. */
@Immutable
internal class TitleActions(
    val onOpen: (SeriesRef) -> Unit,
    val onCopy: (String) -> Unit,
)

/** How long an offer to take something back stays, the length of the Long snackbar of the Android app. */
internal const val OFFER_MILLIS: Long = 10_000

private const val NO_OFFER = -1L
private val CLOSE_BUTTON = 32.dp
private val CLOSE_GLYPH = 18.dp

/**
 * The offer to take something back, in a pane of glass at the foot of the page. It goes after [visibleMillis], when [onAction] is
 * pressed or when it is closed. [onDismiss] runs for the timeout and the close button, never after [onAction]. A second offer has a
 * new [offerId], so it is shown again whatever happened to the first.
 */
@Composable
internal fun OfferBar(
    offerId: Long?,
    text: String,
    actionLabel: String,
    closeLabel: String,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    visibleMillis: Long = OFFER_MILLIS,
) {
    val dismiss by rememberUpdatedState(onDismiss)
    var answered by remember { mutableLongStateOf(NO_OFFER) }
    LaunchedEffect(offerId) {
        val id = offerId ?: return@LaunchedEffect
        delay(visibleMillis)
        answered = id
        dismiss()
    }
    if (offerId == null || offerId == answered) return
    val theme = MaterialTheme.panel
    GlassPane(
        modifier.semantics { liveRegion = LiveRegionMode.Polite },
        padding = PaddingValues(start = 18.dp, top = 6.dp, end = 8.dp, bottom = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dimens.spaceS)) {
            Text(
                text,
                Modifier.weight(1f, fill = false),
                style = theme.typography.style(TextRole.Meta).copy(color = theme.text),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            TextAction(
                actionLabel,
                {
                    answered = offerId
                    onAction()
                },
            )
            Box(
                Modifier
                    .size(CLOSE_BUTTON)
                    .interactive(
                        {
                            answered = offerId
                            dismiss()
                        },
                        CircleShape,
                    ).semantics { contentDescription = closeLabel },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Close, null, Modifier.size(CLOSE_GLYPH), tint = theme.textMuted)
            }
        }
    }
}

/** The room under the last row for the offer bar, so the bar never covers the last title. */
internal val OFFER_LIFT = 72.dp

/** The round button of a header while its work runs: the size and glass of a [moe.boundless.desktop.ui.RoundButton] with a spinner. */
@Composable
internal fun BusyButton(
    description: String,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    Box(
        modifier
            .size(BUSY_BUTTON)
            .glassFill(theme, PanelRadius.Pill, neutral = true, oval = true)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        AppSpinner(size = BUSY_SPINNER)
    }
}

private val BUSY_BUTTON = 40.dp
private val BUSY_SPINNER = 20.dp

private const val TAB_SCROLL_KEY = "tabs-scroll"
private const val PUSHED_SCROLL_KEY = "tabs-scroll-pushed"

/**
 * The places in the lists of these pages. A page pushed over the window keeps its own, apart from the tab's, since a link can push
 * the page of a tab that is showing underneath, and two lists must never share one scroll state.
 */
@Composable
internal fun rememberTabScroll(pushed: Boolean): TabScroll {
    val holders = LocalHolders.current
    val key = if (pushed) PUSHED_SCROLL_KEY else TAB_SCROLL_KEY
    return remember(holders, key) { holders.of(TabScroll::class, key) { TabScroll() } }
}
