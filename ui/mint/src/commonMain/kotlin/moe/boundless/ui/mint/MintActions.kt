package moe.boundless.ui.mint

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** How a [MintTextAction] reads: bone for the main one, dim for a quiet one, the accent for the one that is on. */
public enum class MintTone {
    Bone,
    Dim,
    Accent,

    /** A destructive action. */
    Error,
}

/**
 * A text link in mono capitals, the quiet action of a bar or a sheet. Under the pointer or pressed an underline grows from the left,
 * as the site's links do. [dot] adds the accent dot after the words, for a setting that is on. The target is at least 48 dp high.
 */
@Composable
public fun MintTextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: MintTone = MintTone.Bone,
    enabled: Boolean = true,
    dot: Boolean = false,
    description: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val accent = LocalMintAccent.current
    val base =
        when (tone) {
            MintTone.Bone -> MintColors.Bone
            MintTone.Dim -> MintColors.Dim
            MintTone.Accent -> accent
            MintTone.Error -> MintColors.ErrorInk
        }
    val color by animateColorAsState(if (enabled) base else MintColors.Dim.copy(alpha = 0.45f), tween(200))
    val rule by animateFloatAsState(
        if (enabled &&
            (hovered || pressed || focused)
        ) {
            1f
        } else {
            0f
        },
        tween(MintMotion.PRESS_MS, easing = MintMotion.Ease),
    )
    Box(
        modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (description != null) contentDescription = description }
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            MonoLabel(
                text,
                Modifier.drawBehind {
                    val thickness =
                        1
                            .dp
                            .toPx()
                            .roundToInt()
                            .coerceAtLeast(1)
                            .toFloat()
                    val top = (size.height + 2.dp.toPx()).roundToInt().toFloat()
                    drawRect(color, Offset(0f, top), Size((size.width * rule).roundToInt().toFloat(), thickness))
                },
                color,
            )
            if (dot) AccentDot()
        }
    }
}

/** A choice among several, one row: its words, and the accent dot at the end when it is the one in force. Sheets list these. */
@Composable
public fun MintOptionRow(
    text: String,
    chosen: Boolean,
    onChoose: () -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
    trailing: String? = null,
) {
    val fonts = LocalMintFonts.current
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(chosen, role = Role.RadioButton, onClick = onChoose)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BasicText(text, style = MintType.title(fonts).copy(color = if (chosen) MintColors.Bone else MintColors.Body))
            if (note != null) BasicText(note, style = MintType.label(fonts))
        }
        if (trailing != null) MonoLabel(trailing, color = MintColors.Dim)
        Box(Modifier.size(14.dp), contentAlignment = Alignment.Center) { if (chosen) AccentDot(size = 8.dp) }
    }
}

/** An action in a sheet, one row: its words, a [note] under them, and [trailing] in mono at the end. Dim and dead when [enabled] is off. */
@Composable
public fun MintActionRow(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    trailing: String? = null,
    note: String? = null,
) {
    val fonts = LocalMintFonts.current
    val color = if (enabled) MintColors.Bone else MintColors.Dim.copy(alpha = 0.45f)
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BasicText(text, style = MintType.title(fonts).copy(color = color))
            if (note != null) BasicText(note, style = MintType.label(fonts))
        }
        if (trailing != null) MonoLabel(trailing, color = MintColors.Dim)
    }
}

/**
 * A mark that acts: [mark] is drawn in a target at least 44 dp square, placed by [contentAlignment] (the start of it for the first
 * mark of a bar, so it lines up with the page), and [description] is what a screen reader says. The back arrow of a bar, the cross
 * that clears a field.
 */
@Composable
public fun MintMarkButton(
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.Center,
    mark: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier
            .sizeIn(minWidth = 44.dp, minHeight = 44.dp)
            .clickable(onClickLabel = description, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = contentAlignment,
        content = mark,
    )
}

/**
 * A choice among a few, set in a row that wraps: the words in mono, the one in force in bone with an accent rule under it. For the
 * choices that fit a line each (a display mode, a size); a long list is [MintOptionRow]s. [optionModifier] gives each its own modifier.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun <T> MintChoices(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    optionModifier: (T) -> Modifier = { Modifier },
    /** A typeface to show an option's own name in, such as a font choice; null keeps the mono label. */
    labelFont: (T) -> FontFamily? = { null },
) {
    val accent = LocalMintAccent.current
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        options.forEach { option ->
            key(option) {
                val chosen = option == selected
                val color by animateColorAsState(if (chosen) MintColors.Bone else MintColors.Dim, tween(300))
                val rule by animateFloatAsState(if (chosen) 1f else 0f, tween(MintMotion.PRESS_MS, easing = MintMotion.Ease))
                Box(
                    optionModifier(option)
                        .heightIn(min = 44.dp)
                        .selectable(chosen, role = Role.RadioButton) { onSelect(option) },
                    contentAlignment = Alignment.Center,
                ) {
                    val underline =
                        Modifier.drawBehind {
                            val thickness =
                                2
                                    .dp
                                    .toPx()
                                    .roundToInt()
                                    .coerceAtLeast(1)
                                    .toFloat()
                            val top = (size.height + 5.dp.toPx()).roundToInt().toFloat()
                            drawRect(accent, Offset(0f, top), Size((size.width * rule).roundToInt().toFloat(), thickness))
                        }
                    val family = labelFont(option)
                    if (family != null) {
                        BasicText(
                            label(option),
                            underline,
                            style = MintType.body(LocalMintFonts.current).copy(color = color, fontFamily = family, fontSize = 15.sp),
                            maxLines = 1,
                        )
                    } else {
                        MonoLabel(label(option), underline, color)
                    }
                }
            }
        }
    }
}

/** A choice that can be on with others, one row: its words and a small square, filled in the accent with an ink tick when on. */
@Composable
public fun MintCheckRow(
    text: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    trailing: String? = null,
) {
    MintTriCheckRow(text, if (checked) ToggleableState.On else ToggleableState.Off, { onChange(!checked) }, modifier, trailing)
}

/**
 * [MintCheckRow] with a third state, for a choice that covers several things of which only some are on: the square is outlined in the
 * accent with a dash. [description] is what a screen reader says for the state.
 */
@Composable
public fun MintTriCheckRow(
    text: String,
    state: ToggleableState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    description: String? = null,
) {
    val fonts = LocalMintFonts.current
    val accent = LocalMintAccent.current
    val on = state == ToggleableState.On
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .triStateToggleable(state, role = Role.Checkbox, onClick = onClick)
            .semantics { if (description != null) stateDescription = description }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BasicText(
            text,
            Modifier.weight(1f),
            style = MintType.title(fonts).copy(color = if (state == ToggleableState.Off) MintColors.Body else MintColors.Bone),
        )
        if (trailing != null) MonoLabel(trailing, color = MintColors.Dim)
        Box(
            Modifier
                .size(18.dp)
                .background(if (on) accent else Color.Transparent)
                .drawBehind {
                    when (state) {
                        ToggleableState.On -> {
                            val tick = Path()
                            tick.moveTo(size.width * 0.24f, size.height * 0.54f)
                            tick.lineTo(size.width * 0.43f, size.height * 0.72f)
                            tick.lineTo(size.width * 0.78f, size.height * 0.30f)
                            drawPath(tick, MintColors.Ink, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }

                        ToggleableState.Indeterminate -> {
                            drawRect(accent, style = Stroke(1.dp.toPx()))
                            val dash = 2.dp.toPx()
                            drawRect(accent, Offset(size.width * 0.28f, (size.height - dash) / 2f), Size(size.width * 0.44f, dash))
                        }

                        ToggleableState.Off -> {
                            drawRect(MintColors.Dim, style = Stroke(1.dp.toPx()))
                        }
                    }
                },
        )
    }
}
