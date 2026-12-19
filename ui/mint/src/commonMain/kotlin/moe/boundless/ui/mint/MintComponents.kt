package moe.boundless.ui.mint

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** A hairline rule across its parent, or down it when [vertical]. */
@Composable
public fun Hairline(
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
) {
    val size = if (vertical) Modifier.width(MintMetrics.Hairline).fillMaxHeight() else Modifier.height(MintMetrics.Hairline).fillMaxWidth()
    Box(modifier.then(size).background(MintColors.Line))
}

/** A label in the mono face, in capitals. */
@Composable
public fun MonoLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MintColors.Dim,
    maxLines: Int = 1,
) {
    BasicText(text.mintCaps(), modifier, style = MintType.label(LocalMintFonts.current).copy(color = color), maxLines = maxLines)
}

/** A small round mark in the accent, for something new or the place one is at. */
@Composable
public fun AccentDot(
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 6.dp,
) {
    Box(modifier.size(size).clip(CircleShape).background(LocalMintAccent.current))
}

/**
 * The Mint button: a bone pill with its label in wide capitals and a dark round knob holding an arrow that points up and right. Pressed
 * or under the pointer the pill turns to the reader's accent and the arrow turns to point right. [dark] inverts it, for a bone panel;
 * [play] puts a play triangle in the knob in place of the arrow.
 */
@Composable
public fun MintButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    play: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val active = pressed || hovered
    val face = if (dark) MintColors.Ink else MintColors.Bone
    val knob = if (dark) MintColors.Bone else MintColors.Ink
    val accent = LocalMintAccent.current
    val focused by interaction.collectIsFocusedAsState()
    val fill by animateColorAsState(if (active) accent else face, tween(300))
    val label by animateColorAsState(if (active) MintColors.Ink else knob, tween(300))
    val turn by animateFloatAsState(if (active) 0f else -45f, tween(MintMotion.PRESS_MS, easing = MintMotion.Ease))
    Row(
        modifier
            .height(MintMetrics.ButtonHeight)
            .clip(CircleShape)
            .background(fill)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .then(if (focused) Modifier.border(2.dp, MintColors.Bone, CircleShape) else Modifier)
            .padding(start = 24.dp, end = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        BasicText(text.mintCaps(), style = MintType.button(LocalMintFonts.current).copy(color = label), maxLines = 1)
        Box(Modifier.size(MintMetrics.ButtonKnob).clip(CircleShape).background(knob), contentAlignment = Alignment.Center) {
            if (play) {
                PlayGlyph(face, Modifier.size(14.dp))
            } else {
                Arrow(color = face, modifier = Modifier.size(16.dp).rotate(turn))
            }
        }
    }
}

/** A filled triangle pointing right, for the button that starts playback. */
@Composable
private fun PlayGlyph(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val triangle = Path()
        triangle.moveTo(size.width * 0.18f, 0f)
        triangle.lineTo(size.width, size.height / 2)
        triangle.lineTo(size.width * 0.18f, size.height)
        triangle.close()
        drawPath(triangle, color)
    }
}

/** An arrow pointing right, drawn in lines so it is crisp at any size. */
@Composable
public fun Arrow(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val stroke = size.minDimension * 0.12f
        val midY = size.height / 2
        drawLine(color, Offset(0f, midY), Offset(size.width, midY), stroke, StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.55f, size.height * 0.15f), Offset(size.width, midY), stroke, StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.55f, size.height * 0.85f), Offset(size.width, midY), stroke, StrokeCap.Round)
    }
}

/** A cross drawn in lines, for closing and clearing. */
@Composable
public fun Cross(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val stroke = size.minDimension * 0.12f
        drawLine(color, Offset(0f, 0f), Offset(size.width, size.height), stroke, StrokeCap.Round)
        drawLine(color, Offset(size.width, 0f), Offset(0f, size.height), stroke, StrokeCap.Round)
    }
}

/**
 * Keeps a chosen item of a sideways strip inside the strip by moving the strip's own [strip] state. It does not ask to be brought
 * into view: that request climbs to every scrollable parent, and a page that holds the strip scrolled itself on opening to reveal
 * the tabs whenever they sat near the foot of the screen, which cut the headline off.
 */
@Composable
public fun Modifier.revealInStrip(
    strip: ScrollState,
    viewportPx: Int,
    chosen: Boolean,
): Modifier {
    var left by remember { mutableIntStateOf(0) }
    var width by remember { mutableIntStateOf(0) }
    LaunchedEffect(chosen, left, width, viewportPx) {
        if (!chosen || width <= 0 || viewportPx <= 0) return@LaunchedEffect
        when {
            left < strip.value -> strip.animateScrollTo(left)
            left + width > strip.value + viewportPx -> strip.animateScrollTo(left + width - viewportPx)
        }
    }
    return onGloballyPositioned {
        left = it.positionInParent().x.roundToInt()
        width = it.size.width
    }
}

/**
 * Mono text tabs over a hairline: the chosen one in bone with an accent rule under it, the rest dim. Replaces the segmented pickers.
 * With [scrollable] the row slides sideways when the words are wider than the screen and keeps the chosen tab in view. [tabModifier]
 * gives each tab its own modifier (a test tag, say).
 */
@Composable
public fun <T> MonoTabs(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = false,
    tabModifier: (T) -> Modifier = { Modifier },
    scrollState: ScrollState? = null,
) {
    var viewport by remember { mutableIntStateOf(0) }
    Column(modifier.fillMaxWidth().onSizeChanged { viewport = it.width }) {
        // A row rebuilt with each page takes [scrollState] from the page, so it stays where it was instead of sliding back over.
        val owned = rememberScrollState()
        val strip = scrollState ?: owned
        val slide = if (scrollable) Modifier.horizontalScroll(strip) else Modifier
        Row(slide, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            val accent = LocalMintAccent.current
            options.forEach { option ->
                key(option) {
                    val chosen = option == selected
                    val color by animateColorAsState(if (chosen) MintColors.Bone else MintColors.Dim, tween(300))
                    val rule by animateFloatAsState(if (chosen) 1f else 0f, tween(MintMotion.PRESS_MS, easing = MintMotion.Ease))
                    MonoLabel(
                        label(option),
                        tabModifier(option)
                            .then(if (scrollable) Modifier.revealInStrip(strip, viewport, chosen) else Modifier)
                            .semantics { this.selected = chosen }
                            .clickable(role = Role.Tab) { onSelect(option) }
                            .padding(vertical = 12.dp)
                            .drawBehind {
                                // Whole pixels: a stroke centred on a pixel edge is drawn half bright over two rows at 100 and 125 percent.
                                val thickness =
                                    2
                                        .dp
                                        .toPx()
                                        .roundToInt()
                                        .coerceAtLeast(1)
                                        .toFloat()
                                val top = (size.height + 5.dp.toPx()).roundToInt().toFloat()
                                drawRect(accent, Offset(0f, top), Size((size.width * rule).roundToInt().toFloat(), thickness))
                            },
                        color = color,
                    )
                }
            }
        }
        Hairline()
    }
}
