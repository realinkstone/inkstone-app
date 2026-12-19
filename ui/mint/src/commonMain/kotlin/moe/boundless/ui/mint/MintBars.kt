package moe.boundless.ui.mint

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** One destination of [MintBottomBar]. [icon] draws in the tint it is given; [dot] marks something new with an accent dot. */
public class MintBarItem(
    public val key: String,
    public val label: String,
    public val dot: Boolean = false,
    public val icon: (@Composable (tint: Color) -> Unit)? = null,
)

/**
 * The top of a screen, the same on every platform: a back arrow when [onBack] is given, the title in mono, and [actions] at the end.
 * Flat on the page, no glass; [rule] draws a hairline under it. [overCover] sets the back arrow on a dark disc, for a bar laid on a
 * picture, so it reads on the brightest one; an action can use [mintCoverDisc] to match.
 */
@Composable
public fun MintTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    backLabel: String = "Back",
    rule: Boolean = false,
    overCover: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(modifier.fillMaxWidth()) {
        // Over a picture the discs stand a little into the gutter, so the arrow inside still lines up with the text below.
        val inset = if (overCover) MintMetrics.Gutter - 12.dp else MintMetrics.Gutter
        Row(
            Modifier.fillMaxWidth().heightIn(min = MintMetrics.BarHeight).padding(horizontal = inset),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (onBack != null) {
                Box(
                    Modifier
                        .sizeIn(minWidth = 44.dp, minHeight = 44.dp)
                        .then(if (overCover) Modifier.mintCoverDisc() else Modifier)
                        .clickable(onClickLabel = backLabel, role = Role.Button, onClick = onBack)
                        .semantics { contentDescription = backLabel },
                    contentAlignment = if (overCover) Alignment.Center else Alignment.CenterStart,
                ) { Arrow(MintColors.Bone, Modifier.size(14.dp).rotate(180f)) }
            }
            MonoLabel(title, Modifier.weight(1f).semantics { heading() }, MintColors.Bone)
            actions()
        }
        if (rule) Hairline()
    }
}

/**
 * The tab bar at the foot of the app, the same on every platform: a hairline over the page colour, each tab a mono label under its
 * icon, the picked one in bone with an accent rule along the top. The caller adds the bottom inset to [modifier].
 */
@Composable
public fun MintBottomBar(
    items: List<MintBarItem>,
    current: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = LocalMintAccent.current
    Column(modifier.fillMaxWidth().background(MintColors.Page)) {
        Hairline()
        Row(Modifier.fillMaxWidth().heightIn(min = MintMetrics.BarHeight)) {
            items.forEach { item ->
                val on = item.key == current
                val tint by animateColorAsState(
                    if (on) MintColors.Bone else MintColors.Dim,
                    tween(MintMotion.PRESS_MS, easing = MintMotion.Ease),
                )
                val rule by animateFloatAsState(if (on) 1f else 0f, tween(MintMotion.PRESS_MS, easing = MintMotion.Ease))
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .heightIn(min = MintMetrics.BarHeight)
                        .semantics { selected = on }
                        .clickable(role = Role.Tab) { onSelect(item.key) }
                        .drawBehind {
                            val half = size.width * 0.28f * rule
                            if (half > 0f) {
                                drawLine(accent, Offset(center.x - half, 0f), Offset(center.x + half, 0f), strokeWidth = 2.dp.toPx())
                            }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
                ) {
                    item.icon?.let { Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) { it(tint) } }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        MonoLabel(item.label, color = tint)
                        if (item.dot) AccentDot()
                    }
                }
            }
        }
    }
}

/** A solid band of the page colour over the status bar, so content scrolled under it never meets the clock. No blur, no glass. */
@Composable
public fun MintStatusBand(
    height: Dp,
    modifier: Modifier = Modifier,
) {
    if (height > 0.dp) Box(modifier.fillMaxWidth().height(height).background(MintColors.Page))
}

/** A round dark ground for a control laid on a picture: flat, no blur, so bone reads on any cover. */
public fun Modifier.mintCoverDisc(): Modifier = clip(CircleShape).background(MintColors.Page.copy(alpha = 0.5f))
