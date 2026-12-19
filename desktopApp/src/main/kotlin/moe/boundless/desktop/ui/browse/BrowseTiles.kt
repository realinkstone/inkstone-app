package moe.boundless.desktop.ui.browse

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay
import moe.boundless.core.model.design.TextRole
import moe.boundless.desktop.ui.RemoteImage
import moe.boundless.desktop.ui.common.ContextMenuArea
import moe.boundless.desktop.ui.common.FitLabel
import moe.boundless.desktop.ui.common.RatingChip
import moe.boundless.desktop.ui.common.StatusChip
import moe.boundless.desktop.ui.common.chipLabel
import moe.boundless.feature.browse.TitleCard
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.panel.GlassPane
import moe.boundless.kmp.ui.panel.PosterCaption
import moe.boundless.kmp.ui.panel.PosterCover
import moe.boundless.kmp.ui.theme.panel

private const val INFO_DELAY_MS = 650L
private const val LIFT_SCALE = 1.03f
private val ADD_SIZE = 30.dp
private val INFO_WIDTH = 252.dp
private val FOCUS_RING = 2.dp
private val ROW_COVER = 54.dp

/** The line under a title: how it stands and how far it runs, or nothing when the source said neither. */
internal fun TitleCard.subtitle(): String? =
    listOfNotNull(status.chipLabel(), shownChapterCount()?.let { BrowseText.chapters(it) }).joinToString(" · ").ifEmpty { null }

/**
 * One title of the catalog in the layout the reader chose. The pointer over it lifts the cover, shows the one click add button and,
 * after a short rest, the quick look with the facts the source gave; the keyboard ring and the same quick look (Space) come from the
 * grid's cursor. A tap hands the cell to [onPicked] first, so the grid's cursor follows the mouse. The tile itself takes no focus: the
 * grid is the one stop, and the arrows move inside it.
 */
@Composable
internal fun BrowseTile(
    card: TitleCard,
    context: CoverContext,
    mode: BrowseViewMode,
    focused: Boolean,
    previewing: Boolean,
    onPicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val reduced = rememberReduceMotion()
    val lift = animateFloatAsState(if (hovered && !reduced) LIFT_SCALE else 1f, tween(120), label = "tileLift")
    val quickLook = rememberQuickLook(hovered) || previewing
    ContextMenuArea(entries = { context.menu(card) }, modifier = modifier.testTag(BrowseTags.cell(card.mangaId))) {
        val body =
            Modifier
                .hoverable(hover)
                .clip(theme.shapes.tile)
                .focusRing(focused, theme.shapes.tile)
                .pointerHoverIcon(PointerIcon.Hand)
                .pointerInput(card.mangaId) {
                    detectTapGestures(onTap = {
                        onPicked()
                        context.onTap(card)
                    })
                }.padding(if (mode == BrowseViewMode.Covers) 2.dp else 4.dp)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    onClick(label = BrowseText.OPEN_TITLE) {
                        context.onTap(card)
                        true
                    }
                }
        if (mode.isRows) {
            RowBody(card, context, hovered || focused, body)
        } else {
            Column(body) {
                PosterCover(
                    Modifier.fillMaxWidth().graphicsLayer {
                        scaleX = lift.value
                        scaleY = lift.value
                    },
                    overlay = {
                        CoverBadges(card, context, compact = mode != BrowseViewMode.Comfortable)
                        if (mode ==
                            BrowseViewMode.Covers
                        ) {
                            card.shownChapterCount()?.let { ChapterChip(it, Modifier.align(Alignment.BottomStart)) }
                        }
                        QuickAdd(card, context, hovered || focused, Modifier.align(Alignment.TopEnd))
                    },
                ) { RemoteImage(card.cover, Modifier.fillMaxSize(), card.title, blurred = card.coverBlurred) }
                if (mode.showsCaption) PosterCaption(card.title, meta = card.shownChapterCount()?.let { BrowseText.chapters(it) })
            }
        }
        if (quickLook) QuickLook(card, context)
    }
}

/** The List layout's row: a small cover, the title with its line under it, the rating, and the add button at the end. */
@Composable
private fun RowBody(
    card: TitleCard,
    context: CoverContext,
    active: Boolean,
    modifier: Modifier,
) {
    val theme = MaterialTheme.panel
    val wash = animateFloatAsState(if (active) 1f else 0f, tween(120), label = "rowWash")
    Row(
        modifier.fillMaxWidth().background(theme.text.copy(alpha = 0.07f * wash.value)).padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PosterCover(Modifier.width(ROW_COVER)) {
            RemoteImage(card.cover, Modifier.fillMaxSize(), card.title, blurred = card.coverBlurred)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                card.title,
                style = theme.typography.style(TextRole.RowLabel),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            card.subtitle()?.let {
                Text(
                    it,
                    style = theme.typography.style(TextRole.RowSubtitle),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        card.rating?.let { RatingChip(it, Modifier, onCover = false) }
        if (context.marked(card)) InLibraryChip()
        Box(Modifier.size(ADD_SIZE)) { QuickAdd(card, context, active, Modifier.align(Alignment.Center)) }
    }
}

/** A chip on a cover that says how many chapters the title has, for the layout that has no caption to say it. */
@Composable
private fun ChapterChip(
    count: Int,
    modifier: Modifier,
) {
    FitLabel(
        "$count ch",
        modifier.padding(6.dp).background(Color.Black.copy(alpha = 0.62f), CircleShape).padding(horizontal = 7.dp, vertical = 2.dp),
        style =
            MaterialTheme.panel.typography
                .style(TextRole.Meta)
                .copy(color = Color.White),
    )
}

/**
 * The add to library button that shows over a cover while the pointer is on it: a plus that turns into a check with a small spring when
 * the title is saved, and takes the title out again when pressed on a saved one. Adding says so in a toast with Undo.
 */
@Composable
private fun QuickAdd(
    card: TitleCard,
    context: CoverContext,
    visible: Boolean,
    modifier: Modifier,
) {
    if (card.coverBlurred) return
    val theme = MaterialTheme.panel
    val saved = context.saved(card)
    val reduced = rememberReduceMotion()
    val show = animateFloatAsState(if (visible) 1f else 0f, tween(if (reduced) 0 else 140), label = "addShow")
    val fill = animateFloatAsState(if (saved) 1f else 0f, tween(if (reduced) 0 else 160), label = "addFill")
    val pop = remember { Animatable(1f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(saved) {
        if (first) {
            first = false
            return@LaunchedEffect
        }
        if (!reduced) {
            pop.snapTo(0.55f)
            pop.animateTo(1f, spring(dampingRatio = 0.34f, stiffness = Spring.StiffnessMedium))
        }
    }
    if (show.value <= 0.01f && !visible) return
    val label = if (saved) BrowseText.REMOVE_FROM_LIBRARY else BrowseText.ADD_TO_LIBRARY
    Box(
        modifier
            .padding(6.dp)
            .size(ADD_SIZE)
            .graphicsLayer {
                alpha = show.value
                val s = 0.8f + 0.2f * show.value
                scaleX = s
                scaleY = s
            }.clip(CircleShape)
            .background(lerp(Color.Black.copy(alpha = 0.62f), theme.accent.tint, fill.value))
            .pointerHoverIcon(PointerIcon.Hand)
            .pointerInput(card.mangaId, saved) { detectTapGestures(onTap = { context.quickToggle(card) }) }
            .semantics {
                role = Role.Button
                contentDescription = label
                onClick(label = label) {
                    context.quickToggle(card)
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Outlined.Add, null, Modifier.size(18.dp).graphicsLayer { alpha = 1f - fill.value }, tint = Color.White)
        Icon(
            Icons.Outlined.Check,
            null,
            Modifier.size(18.dp).graphicsLayer {
                alpha = fill.value
                scaleX = pop.value
                scaleY = pop.value
            },
            tint = Color.White,
        )
    }
}

private fun lerp(
    from: Color,
    to: Color,
    fraction: Float,
): Color =
    androidx.compose.ui.graphics
        .lerp(from, to, fraction)

/** True once the pointer has rested on the tile for a moment, and false as soon as it leaves. */
@Composable
private fun rememberQuickLook(hovered: Boolean): Boolean {
    var rested by remember { mutableStateOf(false) }
    LaunchedEffect(hovered) {
        if (hovered) {
            delay(INFO_DELAY_MS)
            rested = true
        } else {
            rested = false
        }
    }
    return rested && hovered
}

/** The quick look: the title in full and what the source says of it, in a pane of glass beside the tile. */
@Composable
private fun QuickLook(
    card: TitleCard,
    context: CoverContext,
) {
    val theme = MaterialTheme.panel
    Popup(popupPositionProvider = BesideTile, properties = PopupProperties(focusable = false)) {
        GlassPane(Modifier.width(INFO_WIDTH), padding = PaddingValues(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(card.title, style = theme.typography.style(TextRole.Title), maxLines = 4, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusChip(card.status, Modifier, onCover = false)
                    card.rating?.let { RatingChip(it, Modifier, onCover = false) }
                    card.shownChapterCount()?.let { Text(BrowseText.chapters(it), style = theme.typography.style(TextRole.Meta)) }
                }
                if (context.saved(card)) {
                    Text(BrowseText.IN_LIBRARY_LINE, style = theme.typography.style(TextRole.Meta).copy(color = theme.accent.tint))
                }
                Text(BrowseText.TILE_KEYS, style = theme.typography.style(TextRole.Meta))
            }
        }
    }
}

/** The quick look sits to the right of its tile, or to the left where the window ends, and never off the window. */
private object BesideTile : PopupPositionProvider {
    private const val GAP = 10

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val right = anchorBounds.right + GAP
        val x = if (right + popupContentSize.width <= windowSize.width) right else anchorBounds.left - GAP - popupContentSize.width
        val y = anchorBounds.top.coerceIn(0, maxOf(0, windowSize.height - popupContentSize.height))
        return IntOffset(maxOf(0, x), y)
    }
}

/** The ring around the tile the grid's cursor is on. */
@Composable
internal fun Modifier.focusRing(
    on: Boolean,
    shape: androidx.compose.ui.graphics.Shape,
): Modifier {
    val ring = MaterialTheme.panel.accent.tint
    return if (on) this.border(FOCUS_RING, ring, shape) else this
}

/** A short line that says a toast is about, shown at the foot of the catalog. */
@Composable
internal fun BoxScope.UndoToastHost(toast: UndoToast) {
    val message = toast.message ?: return
    LaunchedEffect(toast.serial) {
        delay(UNDO_MS)
        toast.dismiss()
    }
    val theme = MaterialTheme.panel
    GlassPane(
        Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp),
        padding = PaddingValues(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                message,
                Modifier.weight(1f, fill = false),
                style = theme.typography.style(TextRole.Meta).copy(color = theme.text),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            moe.boundless.desktop.ui
                .TextAction(BrowseText.UNDO, { toast.undo() })
        }
    }
}

private const val UNDO_MS = 5000L
