package moe.boundless.ui.mint

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The looks of the app's tab bar. Each platform may add its own glass bar beside these; these draw the same everywhere. */
public enum class MintNavStyle {
    /** Flat on the page under a hairline: icon over a mono word, an accent rule over the tab in front. */
    Ledger,

    /** A floating capsule of icons; the tab in front opens into an accent pill with its word. */
    Capsule,

    /** No icons: the words alone, the tab in front set large in the display face under an accent bar. */
    Index,

    /** Each tab its initial in the wide display face; the one in front unfolds into its whole word, closed by an accent point. */
    Initials,

    /** A floating row of discs; the one in front fills with the accent and its word rides above the row. */
    Orbit,
}

/**
 * The tab bar in [style]. [items] are the tabs, [current] the key of the one in front. [inset] is the system inset under the bar:
 * the flat looks fill it with the page, the floating ones stand on a fade of the page that runs down through it.
 */
@Composable
public fun MintNavBar(
    style: MintNavStyle,
    items: List<MintBarItem>,
    current: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    inset: Dp = 0.dp,
) {
    when (style) {
        MintNavStyle.Ledger -> MintBottomBar(items, current, onSelect, modifier.background(MintColors.Page).padding(bottom = inset))
        MintNavStyle.Index -> IndexBar(items, current, onSelect, modifier.background(MintColors.Page).padding(bottom = inset))
        MintNavStyle.Initials -> InitialsBar(items, current, onSelect, modifier.background(MintColors.Page).padding(bottom = inset))
        MintNavStyle.Capsule -> Fade(modifier, inset) { CapsuleBar(items, current, onSelect, Modifier) }
        MintNavStyle.Orbit -> Fade(modifier, inset) { OrbitBar(items, current, onSelect, Modifier) }
    }
}

/** A fade of the page under a floating bar, so the grid going under it reads as going under. */
@Composable
private fun Fade(
    modifier: Modifier,
    inset: Dp,
    bar: @Composable () -> Unit,
) {
    Box(
        modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.45f to MintColors.Page.copy(alpha = 0.82f),
                    1f to MintColors.Page,
                ),
            ).padding(top = 28.dp, bottom = inset),
    ) { bar() }
}

/** How tall [style] stands above the system inset, its fade included, so a page can keep its last row clear of it. */
public fun MintNavStyle.footprintDp(): Int =
    when (this) {
        MintNavStyle.Ledger -> 57
        MintNavStyle.Capsule -> 108
        MintNavStyle.Index -> 61
        MintNavStyle.Initials -> 63
        MintNavStyle.Orbit -> 110
    }

private fun tween500() = tween<Float>(MintMotion.PRESS_MS, easing = MintMotion.Ease)

@Composable
private fun Modifier.tab(
    item: MintBarItem,
    on: Boolean,
    onSelect: (String) -> Unit,
): Modifier =
    semantics {
        selected = on
        contentDescription = item.label
    }.clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        role = Role.Tab,
    ) { onSelect(item.key) }

@Composable
private fun CapsuleBar(
    items: List<MintBarItem>,
    current: String,
    onSelect: (String) -> Unit,
    modifier: Modifier,
) {
    val accent = LocalMintAccent.current
    val shape = RoundedCornerShape(30.dp)
    Box(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 14.dp), contentAlignment = Alignment.Center) {
        Row(
            Modifier
                .height(60.dp)
                .clip(shape)
                .background(MintColors.Raised)
                .border(MintMetrics.Hairline, MintColors.Line, shape)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { item ->
                val on = item.key == current
                val fill by animateColorAsState(if (on) accent else Color.Transparent, tween(MintMotion.PRESS_MS, easing = MintMotion.Ease))
                val tint by animateColorAsState(
                    if (on) MintColors.Ink else MintColors.Dim,
                    tween(MintMotion.PRESS_MS, easing = MintMotion.Ease),
                )
                Row(
                    Modifier
                        .height(44.dp)
                        .clip(CircleShape)
                        .background(fill)
                        .tab(item, on, onSelect)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        item.icon?.let { Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) { it(tint) } }
                        if (item.dot && !on) AccentDot(Modifier.align(Alignment.TopEnd), size = 5.dp)
                    }
                    AnimatedVisibility(
                        on,
                        enter = expandHorizontally(tween(MintMotion.PRESS_MS, easing = MintMotion.Ease)) + fadeIn(),
                        exit = shrinkHorizontally(tween(MintMotion.PRESS_MS, easing = MintMotion.Ease)) + fadeOut(),
                    ) {
                        MonoLabel(item.label, Modifier.padding(start = 8.dp, end = 2.dp), MintColors.Ink)
                    }
                }
            }
        }
    }
}

@Composable
private fun IndexBar(
    items: List<MintBarItem>,
    current: String,
    onSelect: (String) -> Unit,
    modifier: Modifier,
) {
    val accent = LocalMintAccent.current
    val fonts = LocalMintFonts.current
    Column(modifier.fillMaxWidth().background(MintColors.Page)) {
        Hairline()
        Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            items.forEach { item ->
                val on = item.key == current
                val bar by animateDpAsState(if (on) 18.dp else 0.dp, tween(MintMotion.PRESS_MS, easing = MintMotion.Ease))
                Column(
                    Modifier.weight(1f).height(60.dp).tab(item, on, onSelect),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(Modifier.width(bar).height(3.dp).background(accent))
                    Box(Modifier.height(28.dp), contentAlignment = Alignment.Center) {
                        AnimatedContent(on, transitionSpec = { fadeIn(tween500()) togetherWith fadeOut(tween500()) }) { big ->
                            if (big) {
                                BasicText(
                                    item.label,
                                    style =
                                        MintType
                                            .title(
                                                fonts,
                                            ).copy(fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Clip,
                                )
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    MonoLabel(item.label, color = MintColors.Dim)
                                    if (item.dot) AccentDot(size = 5.dp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InitialsBar(
    items: List<MintBarItem>,
    current: String,
    onSelect: (String) -> Unit,
    modifier: Modifier,
) {
    val accent = LocalMintAccent.current
    val style = MintType.display(LocalMintFonts.current).copy(fontSize = 23.sp, letterSpacing = 0.sp)
    val unfold = tween<androidx.compose.ui.unit.IntSize>(MintMotion.PRESS_MS, easing = MintMotion.Ease)
    Column(modifier.fillMaxWidth()) {
        Hairline()
        Row(
            Modifier.fillMaxWidth().height(62.dp).padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { item ->
                val on = item.key == current
                val tint by animateColorAsState(
                    if (on) MintColors.Bone else MintColors.Dim,
                    tween(MintMotion.PRESS_MS, easing = MintMotion.Ease),
                )
                val word = item.label.mintCaps()
                // The first letter alone, or the shortest start no other word shares (Biblioteca and Buscar both begin with B).
                val lead = (1..word.length).firstOrNull { n -> items.count { it.label.mintCaps().take(n) == word.take(n) } == 1 } ?: 1
                Box(Modifier.height(62.dp).tab(item, on, onSelect).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicText(word.take(lead), style = style, color = { tint }, maxLines = 1, softWrap = false)
                        // The rest of the word slides out of the initial, then the point lands.
                        AnimatedVisibility(
                            on,
                            enter = expandHorizontally(unfold, expandFrom = Alignment.Start) + fadeIn(tween500()),
                            exit = shrinkHorizontally(unfold, shrinkTowards = Alignment.Start) + fadeOut(tween500()),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                BasicText(word.drop(lead), style = style, color = { tint }, maxLines = 1, softWrap = false)
                                Box(Modifier.padding(start = 3.dp, top = 12.dp).size(6.dp).background(accent))
                            }
                        }
                    }
                    if (item.dot && !on) AccentDot(Modifier.align(Alignment.TopEnd).padding(top = 16.dp), size = 5.dp)
                }
            }
        }
    }
}

@Composable
private fun OrbitBar(
    items: List<MintBarItem>,
    current: String,
    onSelect: (String) -> Unit,
    modifier: Modifier,
) {
    val accent = LocalMintAccent.current
    Row(
        modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.Top,
    ) {
        items.forEach { item ->
            val on = item.key == current
            val fill by animateColorAsState(if (on) accent else MintColors.Raised, tween(MintMotion.PRESS_MS, easing = MintMotion.Ease))
            val tint by animateColorAsState(
                if (on) MintColors.Ink else MintColors.Body,
                tween(MintMotion.PRESS_MS, easing = MintMotion.Ease),
            )
            val grow by animateFloatAsState(if (on) 1.08f else 1f, tween500())
            Column(Modifier.tab(item, on, onSelect), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(52.dp)
                        .scale(grow)
                        .clip(CircleShape)
                        .background(fill)
                        .border(MintMetrics.Hairline, if (on) Color.Transparent else MintColors.Line, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    item.icon?.let { Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) { it(tint) } }
                    if (item.dot && !on) AccentDot(Modifier.align(Alignment.TopEnd).padding(top = 11.dp, end = 11.dp), size = 6.dp)
                }
                // The word under the disc in front; the others keep the same room so the row never shifts.
                Box(Modifier.width(52.dp).height(18.dp), contentAlignment = Alignment.BottomCenter) {
                    androidx.compose.animation.AnimatedVisibility(on, enter = fadeIn(tween500()), exit = fadeOut(tween500())) {
                        BasicText(
                            item.label.mintCaps(),
                            style = MintType.label(LocalMintFonts.current).copy(color = MintColors.Bone, fontSize = 9.sp),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Visible,
                        )
                    }
                }
            }
        }
    }
}
