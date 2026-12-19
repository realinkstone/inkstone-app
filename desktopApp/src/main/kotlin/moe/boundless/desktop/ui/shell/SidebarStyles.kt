package moe.boundless.desktop.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.desktop.ui.HoverTip
import moe.boundless.desktop.ui.focusRing
import moe.boundless.ui.mint.AccentDot
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintGlyph
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintMotion
import moe.boundless.ui.mint.MintNavStyle
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel

/**
 * [items] in [style], the sidebar form of the Tab bar looks: Ledger rows under an accent rule, a Capsule pod whose tab in front fills
 * with the accent, the Index of words, the Initials that unfold, the Orbit of discs. [current] is the key of the item in front, [labels]
 * how much of each name shows (none on the rail), [rail] the folded sidebar.
 */
@Composable
internal fun SidebarTabs(
    style: MintNavStyle,
    items: List<SidebarItem>,
    current: String,
    labels: Float,
    rail: Boolean,
    onPick: (String) -> Unit,
) {
    when (style) {
        MintNavStyle.Ledger -> {
            Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items.forEach { LedgerRow(it, it.key == current, labels, onPick) }
            }
        }

        MintNavStyle.Capsule -> {
            val shape = RoundedCornerShape(24.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(MintColors.Raised)
                    .border(MintMetrics.Hairline, MintColors.Line, shape)
                    .padding(5.dp)
                    .selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items.forEach { CapsuleRow(it, it.key == current, labels, onPick) }
            }
        }

        MintNavStyle.Index -> {
            Column(Modifier.fillMaxWidth().selectableGroup()) {
                items.forEach { IndexRow(it, it.key == current, labels, rail, onPick) }
            }
        }

        MintNavStyle.Initials -> {
            Column(Modifier.fillMaxWidth().selectableGroup()) {
                items.forEach { InitialsRow(it, it.key == current, labels, rail, onPick) }
            }
        }

        MintNavStyle.Orbit -> {
            Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items.forEach { OrbitRow(it, it.key == current, labels, onPick) }
            }
        }
    }
}

private fun ease() = tween<Float>(MintMotion.PRESS_MS, easing = MintMotion.Ease)

private fun easeColor() = tween<Color>(MintMotion.PRESS_MS, easing = MintMotion.Ease)

/** A tab's hit area: the pointer hand, a ring under the keyboard, selected for a screen reader, a tip on the rail. */
@Composable
private fun Modifier.sidebarTab(
    item: SidebarItem,
    on: Boolean,
    source: MutableInteractionSource,
    shape: Shape,
    onPick: (String) -> Unit,
): Modifier =
    hoverable(source)
        .pointerHoverIcon(PointerIcon.Hand)
        .focusRing(source, shape)
        .clickable(interactionSource = source, indication = null, role = Role.Tab) { onPick(item.key) }
        .semantics { selected = on }

/** A tab row's press: it gives a little under the finger. */
@Composable
private fun pressScale(source: MutableInteractionSource): Float {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, tween(Motion.HOVER_MS), label = "tabPress")
    return scale
}

/** The tip of a row: its name, with the count, while the name is not on show. */
private fun tipOf(item: SidebarItem): String =
    if (item.badge >
        0
    ) {
        "${item.label}, ${SidebarSections.badgeText(item.badge)} new"
    } else {
        item.label
    }

/** Flat on the page: the glyph and the name, an accent rule on the edge of the tab in front. */
@Composable
private fun LedgerRow(
    item: SidebarItem,
    on: Boolean,
    labels: Float,
    onPick: (String) -> Unit,
) {
    val accent = LocalMintAccent.current
    val shape = RoundedCornerShape(10.dp)
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val rule by animateDpAsState(if (on) 22.dp else 0.dp, tween(MintMotion.PRESS_MS, easing = MintMotion.Ease), label = "ledgerRule")
    val tint by animateColorAsState(if (on || hovered) MintColors.Bone else MintColors.Dim, easeColor(), label = "ledgerTint")
    val wash by animateFloatAsState(
        if (on) {
            0.05f
        } else if (hovered) {
            0.035f
        } else {
            0f
        },
        tween(Motion.HOVER_MS),
        label = "ledgerWash",
    )
    val scale = pressScale(source)
    HoverTip(tipOf(item), enabled = labels < 1f) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(SidebarMetrics.ROW)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.clip(shape)
                .drawBehind { drawRect(MintColors.Bone.copy(alpha = wash)) }
                .sidebarTab(item, on, source, shape, onPick),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .width(2.dp)
                    .height(rule)
                    .background(accent),
            )
            NameRow(
                item,
                labels,
                nameStyle = MintType.title(LocalMintFonts.current).copy(fontSize = 14.sp, lineHeight = 18.sp, color = tint),
                lead = SidebarMetrics.ICON,
                modifier = Modifier.fillMaxSize().padding(horizontal = ROW_PAD),
                on = on,
            ) { MintGlyph(item.glyph, tint, Modifier.size(SidebarMetrics.ICON)) }
        }
    }
}

/** A pod of tabs; the one in front fills with the accent. */
@Composable
private fun CapsuleRow(
    item: SidebarItem,
    on: Boolean,
    labels: Float,
    onPick: (String) -> Unit,
) {
    val accent = LocalMintAccent.current
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val fill by animateColorAsState(if (on) accent else Color.Transparent, easeColor(), label = "capsuleFill")
    val tint by animateColorAsState(
        when {
            on -> MintColors.Ink
            hovered -> MintColors.Bone
            else -> MintColors.Dim
        },
        easeColor(),
        label = "capsuleTint",
    )
    val wash by animateFloatAsState(if (hovered && !on) 0.05f else 0f, tween(Motion.HOVER_MS), label = "capsuleWash")
    val scale = pressScale(source)
    HoverTip(tipOf(item), enabled = labels < 1f) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(40.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.clip(CircleShape)
                .background(fill)
                .drawBehind { drawRect(MintColors.Bone.copy(alpha = wash)) }
                .sidebarTab(item, on, source, CircleShape, onPick),
        ) {
            NameRow(
                item,
                labels,
                nameStyle = MintType.title(LocalMintFonts.current).copy(fontSize = 14.sp, lineHeight = 18.sp, color = tint),
                lead = SidebarMetrics.ICON,
                on = on,
                onAccent = on,
                modifier = Modifier.fillMaxSize().padding(horizontal = 11.dp),
            ) { MintGlyph(item.glyph, tint, Modifier.size(SidebarMetrics.ICON)) }
        }
    }
}

/** A column of discs; the one in front fills with the accent and grows a little. */
@Composable
private fun OrbitRow(
    item: SidebarItem,
    on: Boolean,
    labels: Float,
    onPick: (String) -> Unit,
) {
    val accent = LocalMintAccent.current
    val shape = RoundedCornerShape(24.dp)
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val fill by animateColorAsState(if (on) accent else MintColors.Raised, easeColor(), label = "orbitFill")
    val glyph by animateColorAsState(
        if (on) {
            MintColors.Ink
        } else if (hovered) {
            MintColors.Bone
        } else {
            MintColors.Body
        },
        easeColor(),
        label = "orbitGlyph",
    )
    val name by animateColorAsState(if (on || hovered) MintColors.Bone else MintColors.Dim, easeColor(), label = "orbitName")
    val grow by animateFloatAsState(if (on) 1.08f else 1f, ease(), label = "orbitGrow")
    val scale = pressScale(source)
    HoverTip(tipOf(item), enabled = labels < 1f) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.clip(shape)
                .sidebarTab(item, on, source, shape, onPick),
        ) {
            NameRow(
                item,
                labels,
                nameStyle =
                    MintType.title(LocalMintFonts.current).copy(
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        color = name,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold,
                    ),
                lead = DISC,
                modifier = Modifier.fillMaxSize().padding(horizontal = 9.dp),
                on = on,
            ) {
                Box(
                    Modifier
                        .size(DISC)
                        .graphicsLayer {
                            scaleX = grow
                            scaleY = grow
                        }.clip(CircleShape)
                        .background(fill)
                        .border(MintMetrics.Hairline, if (on) Color.Transparent else MintColors.Line, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { MintGlyph(item.glyph, glyph, Modifier.size(18.dp)) }
            }
        }
    }
}

/** No glyphs: the words alone, the one in front set large under an accent bar; on the rail each its first letter. */
@Composable
private fun IndexRow(
    item: SidebarItem,
    on: Boolean,
    labels: Float,
    rail: Boolean,
    onPick: (String) -> Unit,
) {
    val accent = LocalMintAccent.current
    val fonts = LocalMintFonts.current
    val shape = RoundedCornerShape(8.dp)
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val bar by animateDpAsState(if (on) 18.dp else 0.dp, tween(MintMotion.PRESS_MS, easing = MintMotion.Ease), label = "indexBar")
    val big by animateFloatAsState(if (on) 1f else 0f, ease(), label = "indexBig")
    val dim = if (hovered) MintColors.Bone else MintColors.Dim
    val scale = pressScale(source)
    HoverTip(tipOf(item), enabled = labels < 1f) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (rail) 40.dp else 44.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.clip(shape)
                .sidebarTab(item, on, source, shape, onPick),
            contentAlignment = if (rail) Alignment.Center else Alignment.CenterStart,
        ) {
            if (rail) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    BasicText(
                        item.label.take(1),
                        style =
                            MintType
                                .title(
                                    fonts,
                                ).copy(fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (on) MintColors.Bone else dim),
                    )
                    Box(Modifier.width(bar.coerceAtMost(12.dp)).height(2.dp).background(accent))
                }
            } else {
                Row(
                    Modifier.padding(horizontal = 6.dp).graphicsLayer { alpha = labels },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(Modifier.width(3.dp).height(bar).background(accent))
                    Box(contentAlignment = Alignment.CenterStart) {
                        // The quiet word and the large one cross over, so the column never jumps.
                        MonoLabel(item.label, Modifier.graphicsLayer { alpha = 1f - big }, color = dim)
                        BasicText(
                            item.label,
                            Modifier.graphicsLayer { alpha = big },
                            style = MintType.title(fonts).copy(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold),
                            maxLines = 1, // text-fit: ok a sidebar label that is one line by design
                            softWrap = false, // text-fit: ok a sidebar label that is one line by design
                            overflow = TextOverflow.Clip, // text-fit: ok a tab name in the open sidebar
                        )
                    }
                    if (item.badge > 0) AccentDot(size = 6.dp)
                }
            }
        }
    }
}

/** Each tab its initial in the wide display face; the one in front unfolds into its whole word, closed by an accent point. */
@Composable
private fun InitialsRow(
    item: SidebarItem,
    on: Boolean,
    labels: Float,
    rail: Boolean,
    onPick: (String) -> Unit,
) {
    val accent = LocalMintAccent.current
    val shape = RoundedCornerShape(8.dp)
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val tint by animateColorAsState(if (on || hovered) MintColors.Bone else MintColors.Dim, easeColor(), label = "initialTint")
    val style = MintType.display(LocalMintFonts.current).copy(fontSize = 20.sp, letterSpacing = 0.sp)
    val unfold = tween<IntSize>(MintMotion.PRESS_MS, easing = MintMotion.Ease)
    val word = item.label.uppercase()
    val scale = pressScale(source)
    HoverTip(tipOf(item), enabled = labels < 1f) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(44.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.clip(shape)
                .sidebarTab(item, on, source, shape, onPick),
            contentAlignment = if (rail) Alignment.Center else Alignment.CenterStart,
        ) {
            Row(Modifier.padding(horizontal = if (rail) 0.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(word.take(1), style = style, color = {
                    tint
                }, maxLines = 1, softWrap = false) // text-fit: ok a sidebar label that is one line by design
                // The rest of the word slides out of the initial, then the point lands; on the rail only the point.
                AnimatedVisibility(
                    on && !rail,
                    enter = expandHorizontally(unfold, expandFrom = Alignment.Start) + fadeIn(ease()),
                    exit = shrinkHorizontally(unfold, shrinkTowards = Alignment.Start) + fadeOut(ease()),
                ) {
                    BasicText(
                        word.drop(1),
                        Modifier.graphicsLayer { alpha = labels },
                        style = style,
                        color = { tint },
                        maxLines = 1, // text-fit: ok a sidebar label that is one line by design
                        softWrap = false, // text-fit: ok a sidebar label that is one line by design
                    )
                }
                if (on) Box(Modifier.padding(start = 3.dp, top = 10.dp).size(5.dp).background(accent))
                if (item.badge > 0 && !on) AccentDot(Modifier.padding(start = 4.dp, bottom = 10.dp), size = 5.dp)
            }
        }
    }
}

/**
 * The glyph ([lead] wide, drawn by [glyph]) and the name of a row, with its count. The name keeps its width and the count takes what is
 * left: the whole pill, a narrower one, a dot, and when not even a dot fits it rides the corner of the glyph, as it does on the rail.
 */
@Composable
private fun NameRow(
    item: SidebarItem,
    labels: Float,
    nameStyle: TextStyle,
    lead: Dp,
    modifier: Modifier,
    on: Boolean,
    onAccent: Boolean = false,
    glyph: @Composable () -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val badgeStyle = countStyle()
    // The last count above zero, so the room for the badge is judged by the number on show while the pill shrinks away.
    val lastCount = remember { intArrayOf(0) }
    if (item.badge > 0) lastCount[0] = item.badge
    val countText = SidebarSections.badgeText(lastCount[0])
    val nameDp =
        remember(item.label, nameStyle.fontSize, nameStyle.fontWeight, density) { measuredDp(measurer, item.label, nameStyle, density) }
    val countDp = remember(countText, density) { measuredDp(measurer, countText, badgeStyle, density) }
    // The glyph springs a little when its tab comes to the front; the one in front as the window opens does not.
    val pop = remember { Animatable(1f) }
    val armed = remember { booleanArrayOf(false) }
    val reduce = LocalReduceMotion.current
    LaunchedEffect(on, reduce) {
        if (on && armed[0] && !reduce) {
            pop.snapTo(0.8f)
            pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 460f))
        }
        armed[0] = true
    }
    BoxWithConstraints(modifier) {
        val room = TabRowFit.room(maxWidth.value, lead.value)
        val fit = TabRowFit.pick(room, nameDp, countDp)
        val cornered = fit == BadgeFit.Corner
        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(TabRowFit.GAP_DP.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(lead), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.graphicsLayer {
                        scaleX = pop.value
                        scaleY = pop.value
                    },
                ) { glyph() }
                if (cornered || labels < 1f) {
                    CountBadge(
                        item.badge,
                        Modifier
                            .align(Alignment.TopEnd)
                            .wrapContentSize(Alignment.TopEnd, unbounded = true)
                            .offset(x = 8.dp, y = (-6).dp)
                            .graphicsLayer { alpha = if (cornered) 1f else 1f - labels }
                            .testTag(SidebarTags.CORNER),
                        onAccent = onAccent,
                    )
                }
            }
            BasicText(
                item.label,
                Modifier.weight(1f).graphicsLayer { alpha = labels },
                style = nameStyle,
                maxLines = 1,
                softWrap = false,
                // Folding to the rail clips the name as it fades; at rest in the open sidebar a name that is cut says so.
                overflow = if (labels >= 1f) TextOverflow.Ellipsis else TextOverflow.Clip, // text-fit: ok only while the sidebar folds
            )
            if (labels > 0f && !cornered) {
                CountBadge(item.badge, Modifier.graphicsLayer { alpha = labels }.testTag(SidebarTags.badge(fit)), fit, onAccent)
            }
        }
    }
}

/** The width of [text] in [style] on one line, in dp, with a dp more so a rounding never cuts the last letter. */
private fun measuredDp(
    measurer: TextMeasurer,
    text: String,
    style: TextStyle,
    density: Density,
): Float {
    if (text.isEmpty()) return 0f
    val px = measurer.measure(text, style, TextOverflow.Visible, softWrap = false, maxLines = 1).size.width
    return with(density) { px.toDp().value } + 1f
}

// Each glyph sits in the middle of the rail.
private val ROW_PAD = 16.dp
private val DISC = 34.dp
