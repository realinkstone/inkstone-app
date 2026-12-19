package moe.boundless.desktop.ui.settings

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.design.TextRole
import moe.boundless.desktop.ui.common.FitLabel
import moe.boundless.kmp.ui.panel.PanelDropdownMenu
import moe.boundless.kmp.ui.panel.PanelSegmented
import moe.boundless.kmp.ui.panel.SegmentedOption
import moe.boundless.kmp.ui.panel.SettingsRow
import moe.boundless.kmp.ui.panel.panelSliderColors
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.panel
import kotlin.math.roundToInt

private const val HOVER_WASH = 0.07f
private const val PRESS_WASH = 0.13f
private const val HOVER_MILLIS = 140
private const val PRESS_MILLIS = 60
private const val RING_ALPHA = 0.85f
private const val KEY_FOCUS_AFTER_PRESS_NANOS = 250_000_000L
private const val VALUE_SIZE_SP = 14f
private const val VALUE_LINE_HEIGHT = 1.5f
private const val VALUE_GLASS_WEIGHT = 600
private val VALUE_MAX_WIDTH = 280.dp
private val RING_INSET = 3.dp
private val RING_STROKE = 2.dp
private val RING_RADIUS = 12.dp
private val SLIDER_VALUE_WIDTH = 56.dp

/**
 * The feel of a settings row that does something when it is clicked: the hand cursor, a wash that eases in under the pointer and
 * firms up while the button is down, and an accent ring when the keyboard brings the focus to it (a mouse click leaves no ring). The
 * kit's row has a click and a ripple-free press, but a mouse also wants to see what is under it. A disabled row shows none of it.
 */
@Composable
internal fun Modifier.rowHover(enabled: Boolean = true): Modifier {
    val panel = MaterialTheme.panel
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    var pressed by remember { mutableStateOf(false) }
    var ringShown by remember { mutableStateOf(false) }
    val lastPress = remember { LongArray(1) }
    val target =
        when {
            !enabled -> Color.Transparent
            pressed -> panel.text.copy(alpha = PRESS_WASH)
            hovered -> panel.text.copy(alpha = HOVER_WASH)
            else -> Color.Transparent
        }
    val wash = animateColorAsState(target, tween(if (pressed) PRESS_MILLIS else HOVER_MILLIS), label = "rowWash")
    val ring = panel.accentInk.copy(alpha = RING_ALPHA)
    return this
        .hoverable(source, enabled)
        .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
        .pointerInput(enabled) {
            if (!enabled) return@pointerInput
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    when (event.type) {
                        PointerEventType.Press -> {
                            lastPress[0] = System.nanoTime()
                            pressed = true
                        }

                        PointerEventType.Release, PointerEventType.Exit -> {
                            pressed = false
                        }
                    }
                }
            }
        }.onFocusChanged { state ->
            ringShown = enabled && state.hasFocus && System.nanoTime() - lastPress[0] > KEY_FOCUS_AFTER_PRESS_NANOS
        }.drawBehind { drawRect(wash.value) }
        .drawWithContent {
            drawContent()
            if (ringShown) {
                val inset = RING_INSET.toPx()
                drawRoundRect(
                    color = ring,
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - 2 * inset, size.height - 2 * inset),
                    cornerRadius = CornerRadius(RING_RADIUS.toPx()),
                    style = Stroke(RING_STROKE.toPx()),
                )
            }
        }
}

/** A row with a segmented control under its label, for a choice of a few words. */
@Composable
internal fun <T> SegmentedRow(
    label: String,
    options: List<SegmentedOption<T>>,
    value: T,
    onChange: (T) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    subtitle: String? = null,
    isLast: Boolean = false,
) {
    SettingsRow(
        label = label,
        modifier = modifier,
        icon = icon,
        subtitle = subtitle,
        role = null,
        isLast = isLast,
        below = {
            Spacer(Modifier.height(Dimens.spaceS))
            PanelSegmented(options, value, onChange, Modifier.fillMaxWidth())
        },
    )
}

/**
 * A row that picks one of [options] from a menu: the chosen option and an unfold mark end the row, and the chosen option carries a
 * check in the menu. A disabled row ignores clicks.
 */
@Composable
internal fun <T> MenuRow(
    label: String,
    value: T,
    options: List<T>,
    labelOf: (T) -> String,
    onChange: (T) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    subtitle: String? = null,
    isLast: Boolean = false,
    enabled: Boolean = true,
) {
    val theme = MaterialTheme.panel
    var open by remember { mutableStateOf(false) }
    val valueStyle =
        remember(theme) {
            val base = theme.typography.style(TextRole.Body)
            base.copy(
                color = theme.textMuted,
                fontSize = VALUE_SIZE_SP.sp,
                lineHeight = (VALUE_SIZE_SP * VALUE_LINE_HEIGHT).sp,
                fontWeight = if (theme.isGlass) FontWeight(VALUE_GLASS_WEIGHT) else base.fontWeight,
            )
        }
    val optionStyle = remember(theme) { theme.typography.style(TextRole.RowLabel).copy(color = theme.text) }
    SettingsRow(
        label = label,
        modifier = modifier.rowHover(enabled),
        icon = icon,
        subtitle = subtitle,
        onClick = if (enabled) ({ open = true }) else null,
        role = Role.DropdownList,
        isLast = isLast,
        trailing = {
            Box {
                Row(Modifier.widthIn(max = VALUE_MAX_WIDTH), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        labelOf(value),
                        Modifier.weight(1f, fill = false),
                        style = valueStyle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Rounded.UnfoldMore, null, Modifier.size(17.dp), tint = theme.textMuted)
                }
                PanelDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    for (option in options) {
                        val chosen = option == value
                        DropdownMenuItem(
                            text = { Text(labelOf(option), style = optionStyle) },
                            onClick = {
                                open = false
                                onChange(option)
                            },
                            modifier = Modifier.semantics { selected = chosen },
                            trailingIcon =
                                if (chosen) {
                                    { Icon(Icons.Filled.Check, null, Modifier.size(18.dp), tint = theme.accentInk) }
                                } else {
                                    null
                                },
                        )
                    }
                }
            }
        },
    )
}

/**
 * A row with a slider over whole steps whose preview is live: [onChange] runs each time the value moves to another step, so a page
 * that draws the choice (a background, a banner) follows the pointer. The thumb keeps its own position while it is dragged, and
 * takes the stored value again when that changes.
 */
@Composable
internal fun LiveSliderRow(
    title: String,
    value: Int,
    min: Int,
    max: Int,
    format: (Int) -> String,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
    step: Int = 1,
    isLast: Boolean = false,
) {
    var drag by remember(value) { mutableFloatStateOf(value.toFloat()) }
    val shown = ((drag / step).roundToInt() * step).coerceIn(min, max)
    val valueText = format(shown)
    SettingsRow(
        label = title,
        modifier = modifier,
        subtitle = note,
        below = {
            SliderWithValue(
                valueText = valueText,
                slider = {
                    Slider(
                        value = drag,
                        onValueChange = {
                            drag = it
                            val next = ((it / step).roundToInt() * step).coerceIn(min, max)
                            if (next != shown) onChange(next)
                        },
                        modifier =
                            Modifier.weight(1f).semantics {
                                contentDescription = title
                                stateDescription = valueText
                            },
                        valueRange = min.toFloat()..max.toFloat(),
                        steps = ((max - min) / step - 1).coerceAtLeast(0),
                        colors = panelSliderColors(),
                    )
                },
            )
        },
        isLast = isLast,
        role = null,
    )
}

/**
 * A slider with its value to the right of it, in the accent: the value sits on the control's own line, in a fixed width so the track
 * does not change length while the number changes. [slider] draws the slider and takes the free width with `weight(1f)`.
 */
@Composable
internal fun SliderWithValue(
    valueText: String,
    slider: @Composable RowScope.() -> Unit,
) {
    val panel = MaterialTheme.panel
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        slider()
        Spacer(Modifier.width(Dimens.spaceS))
        FitLabel(
            valueText,
            Modifier.width(SLIDER_VALUE_WIDTH),
            style = panel.typography.style(TextRole.RowLabel).copy(color = panel.accentInk),
            textAlign = TextAlign.End,
        )
    }
}
