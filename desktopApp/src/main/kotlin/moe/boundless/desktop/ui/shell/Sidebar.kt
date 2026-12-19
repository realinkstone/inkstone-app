package moe.boundless.desktop.ui.shell

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardDoubleArrowLeft
import androidx.compose.material.icons.outlined.KeyboardDoubleArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.SidebarLayout
import moe.boundless.desktop.app.DesktopBuild
import moe.boundless.desktop.ui.HoverTip
import moe.boundless.desktop.ui.community.CommunityText
import moe.boundless.desktop.ui.focusRing
import moe.boundless.kmp.ui.panel.BrandMark
import moe.boundless.kmp.ui.theme.panel
import moe.boundless.ui.app.mintAccentFor
import moe.boundless.ui.app.mintShade
import moe.boundless.ui.app.shell.mintGlyph
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintGlyphs
import moe.boundless.ui.mint.MintNavStyle
import moe.boundless.ui.mint.MintTheme
import moe.boundless.ui.mint.MintType

/** The numbers of the sidebar, so the window and a test agree on them. */
internal object SidebarMetrics {
    /** The width of the open sidebar: the shared 220. */
    val OPEN: Dp = SidebarLayout.WIDTH.dp

    /** The narrowest and the widest the reader can drag the open sidebar to. */
    val MIN_OPEN: Dp = 196.dp
    val MAX_OPEN: Dp = 340.dp

    /** The width of the rail. */
    val RAIL: Dp = 80.dp

    /** The space left and right of the sidebar's content. */
    val MARGIN: Dp = 14.dp

    val ROW: Dp = 44.dp
    val ICON: Dp = 20.dp

    /** The window width under which the sidebar folds to its rail by itself, until the reader chooses. */
    const val AUTO_RAIL_BELOW_DP = 900f

    /** Whether the sidebar is a rail: the reader's choice when there is one, else by the width of the window. */
    fun rail(
        choice: Boolean?,
        windowWidthDp: Float,
    ): Boolean = choice ?: (windowWidthDp < AUTO_RAIL_BELOW_DP)

    /** The open width the reader dragged to, kept between the narrowest and the widest. */
    fun clampOpen(width: Dp): Dp = width.coerceIn(MIN_OPEN, MAX_OPEN)

    /** The width of the sidebar when it is [fraction] of the way from open (0) to the rail (1); the open width is [open]. */
    fun width(
        fraction: Float,
        open: Dp = OPEN,
    ): Dp = open + (RAIL - open) * fraction.coerceIn(0f, 1f)

    /** How much of the label shows when the sidebar is [fraction] of the way to the rail: all of it open, none past half way. */
    fun labelAlpha(fraction: Float): Float = (1f - fraction.coerceIn(0f, 1f) * 2f).coerceIn(0f, 1f)
}

/** One entry of the sidebar: a tab, or the Community item. */
internal class SidebarItem(
    val key: String,
    val label: String,
    val glyph: ImageVector,
    val badge: Int = 0,
)

private const val COMMUNITY_KEY = "sidebar.community"

/**
 * The Mint sidebar: flat on the page under a hairline edge, the tabs drawn in the reader's [style] (the desktop form of the Tab bar
 * looks), the mark and the arrow that folds it to a rail. Under the tabs come the Continue Reading card ([resume]) and the account
 * ([profile]). [compact] is the rail; [onToggle] is the arrow, left out where the window decides. [openWidth] is the open width and
 * [onResize] lets the reader drag its edge.
 */
@Composable
internal fun Sidebar(
    tabs: List<AppTab>,
    selected: AppTab,
    compact: Boolean = false,
    onToggle: (() -> Unit)? = null,
    openWidth: Dp = SidebarMetrics.OPEN,
    onResize: ((Dp) -> Unit)? = null,
    onResizeDone: () -> Unit = {},
    badges: Map<AppTab, Int> = emptyMap(),
    resume: ResumeCard? = null,
    onResume: () -> Unit = {},
    profile: ProfileFooter = ProfileFooter.Hidden,
    onProfile: () -> Unit = {},
    community: Boolean = false,
    onCommunity: () -> Unit = {},
    communitySelected: Boolean = false,
    style: MintNavStyle = MintNavStyle.Ledger,
    onSelect: (AppTab) -> Unit,
) {
    MintTheme(
        accent = mintAccentFor(MaterialTheme.panel.look.accent.id),
        shade = MaterialTheme.panel.look.mintShade(),
        compactTops = MaterialTheme.panel.look.compactTops,
    ) {
        val reduce = LocalReduceMotion.current
        val fraction by animateFloatAsState(
            targetValue = if (compact) 1f else 0f,
            animationSpec = if (reduce) tween(0) else tween(Motion.SIDEBAR_MS, easing = Motion.Standard),
            label = "sidebarRail",
        )
        val labels = SidebarMetrics.labelAlpha(fraction)
        val asRail = fraction > 0.5f
        val scroll = rememberScrollState()
        val current = if (communitySelected) COMMUNITY_KEY else selected.storedName
        val pick: (String) -> Unit = { key ->
            if (key == COMMUNITY_KEY) onCommunity() else AppTab.ofStoredName(key)?.let(onSelect)
        }
        Box(Modifier.width(SidebarMetrics.width(fraction, openWidth)).fillMaxHeight().background(MintColors.Page)) {
            Column(
                Modifier.fillMaxSize().padding(start = SidebarMetrics.MARGIN, end = SidebarMetrics.MARGIN, top = 16.dp, bottom = 12.dp),
            ) {
                SidebarHeader(asRail, labels, onToggle)
                Spacer(Modifier.height(18.dp))
                // The tabs take the room the header and the foot leave; the list scrolls only in a really short window.
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
                    val items = tabs.map { SidebarItem(it.storedName, it.title(), it.mintGlyph(), badges[it] ?: 0) }
                    SidebarTabs(style, items, current, labels, asRail, pick)
                    if (community) {
                        Spacer(Modifier.height(10.dp))
                        SidebarTabs(
                            style,
                            listOf(SidebarItem(COMMUNITY_KEY, CommunityText.TITLE, MintGlyphs.Community)),
                            current,
                            labels,
                            asRail,
                            pick,
                        )
                    }
                }
                ResumeSection(resume, labels, onResume)
                Hairline(Modifier.padding(vertical = 10.dp))
                ProfileSection(profile, asRail, labels, onProfile)
                if (labels > 0f) {
                    BasicText(
                        "Version ${DesktopBuild.VERSION}",
                        Modifier.padding(start = 4.dp, top = 4.dp).graphicsLayer { alpha = labels },
                        style = MintType.label(LocalMintFonts.current).copy(fontSize = 11.sp),
                        maxLines = 1, // text-fit: ok a sidebar label that is one line by design
                        softWrap = false, // text-fit: ok a sidebar label that is one line by design
                        overflow = TextOverflow.Clip, // text-fit: ok folds with the sidebar
                    )
                }
            }
            Hairline(Modifier.align(Alignment.CenterEnd), vertical = true)
            if (onResize != null && !asRail) {
                ResizeHandle(openWidth, onResize, onResizeDone, Modifier.align(Alignment.CenterEnd))
            }
        }
    }
}

/** The edge of the open sidebar the reader drags to make it wider or narrower; a double click gives it back its own width. */
@Composable
private fun ResizeHandle(
    width: Dp,
    onResize: (Dp) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalMintAccent.current
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    var dragging by remember { mutableStateOf(false) }
    val current by rememberUpdatedState(width)
    val density = LocalDensity.current
    val glow by animateFloatAsState(if (hovered || dragging) 1f else 0f, tween(Motion.HOVER_MS), label = "resizeGlow")
    Box(
        modifier
            .width(HANDLE_WIDTH)
            .fillMaxHeight()
            .padding(vertical = 30.dp)
            .hoverable(source)
            .pointerHoverIcon(PointerIcon(java.awt.Cursor(java.awt.Cursor.E_RESIZE_CURSOR)))
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { onResize(SidebarMetrics.OPEN).also { onDone() } }) }
            .draggable(
                rememberDraggableState { delta -> onResize(SidebarMetrics.clampOpen(current + with(density) { delta.toDp() })) },
                Orientation.Horizontal,
                onDragStarted = { dragging = true },
                onDragStopped = {
                    dragging = false
                    onDone()
                },
            ).semantics { contentDescription = "Resize sidebar" },
        contentAlignment = Alignment.CenterEnd,
    ) {
        Box(
            Modifier
                .width(2.dp)
                .fillMaxHeight()
                .graphicsLayer { alpha = glow }
                .background(accent),
        )
    }
}

private val HANDLE_WIDTH = 10.dp

/** The mark, the word Reader and the arrow; on the rail the mark over the arrow. */
@Composable
private fun SidebarHeader(
    asRail: Boolean,
    labels: Float,
    onToggle: (() -> Unit)?,
) {
    val arrow: @Composable () -> Unit = {
        if (onToggle != null) {
            val description = if (asRail) "Expand sidebar" else "Collapse sidebar"
            HoverTip(description) {
                SidebarArrow(
                    if (asRail) Icons.Outlined.KeyboardDoubleArrowRight else Icons.Outlined.KeyboardDoubleArrowLeft,
                    description,
                    onToggle,
                )
            }
        }
    }
    if (asRail) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BrandMark(size = 30.dp)
            arrow()
        }
    } else {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BrandMark(size = 30.dp)
            BasicText(
                "Reader",
                Modifier.weight(1f).graphicsLayer { alpha = labels },
                style = MintType.title(LocalMintFonts.current).copy(fontSize = 19.sp, fontWeight = FontWeight.Bold),
                maxLines = 1, // text-fit: ok a sidebar label that is one line by design
                softWrap = false, // text-fit: ok a sidebar label that is one line by design
                overflow = TextOverflow.Clip, // text-fit: ok one short word that folds with the sidebar
            )
            arrow()
        }
    }
}

/** The arrow that folds the sidebar: a small round button that lights under the pointer and rings under the keyboard. */
@Composable
private fun SidebarArrow(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val pressed by source.collectIsPressedAsState()
    val wash by animateFloatAsState(if (hovered) 0.08f else 0f, tween(Motion.HOVER_MS), label = "arrowWash")
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, tween(Motion.HOVER_MS), label = "arrowPress")
    Box(
        Modifier
            .size(28.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }.clip(CircleShape)
            .drawBehind { drawRect(MintColors.Bone.copy(alpha = wash)) }
            .hoverable(source)
            .pointerHoverIcon(PointerIcon.Hand)
            .focusRing(source, CircleShape)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(17.dp), tint = if (hovered) MintColors.Bone else MintColors.Dim)
    }
}

/** The name of a tab in the sidebar. */
internal fun AppTab.title(): String =
    when (this) {
        AppTab.Library -> "Library"
        AppTab.Browse -> "Browse"
        AppTab.Search -> "Search"
        AppTab.History -> "History"
        AppTab.More -> "More"
        AppTab.Updates -> "Updates"
        AppTab.Upcoming -> "Upcoming"
        AppTab.Stats -> "Stats"
        AppTab.Community -> "Community"
    }
