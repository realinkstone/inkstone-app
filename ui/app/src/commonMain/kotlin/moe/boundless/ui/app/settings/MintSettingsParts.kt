package moe.boundless.ui.app.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.settings_done
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintOptionRow
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** A whole number set with Less and More around it, in place of a slider. */
@Composable
public fun MintStepperRow(
    title: String,
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
    step: Int = 1,
    tag: String = "stepper",
    format: (Int) -> String = { it.toString() },
) {
    MintLineRow(title, modifier, note) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            MintTextAction(
                "-",
                { onChange((value - step).coerceIn(range)) },
                Modifier.testTag("${tag}_less"),
                enabled = value > range.first,
            )
            MonoLabel(format(value), color = MintColors.Bone)
            MintTextAction("+", { onChange((value + step).coerceIn(range)) }, Modifier.testTag("${tag}_more"), enabled = value < range.last)
        }
    }
}

/** One choice of a [MintPickRow]. */
public class MintPick(
    public val key: String,
    public val label: String,
)

/** A row showing the current choice that opens a sheet of [options] to pick from, for lists too long to lay out in the page. */
@Composable
public fun MintPickRow(
    title: String,
    options: List<MintPick>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
    animate: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    val current = options.firstOrNull { it.key == selected }?.label ?: selected
    MintLineRow(title, modifier, note) {
        MintTextAction(current, { open = true })
    }
    if (open) {
        MintSheet({ open = false }, title = title, doneLabel = stringResource(Res.string.settings_done), animate = animate) {
            for (option in options) {
                MintOptionRow(option.label, option.key == selected, {
                    onSelect(option.key)
                    open = false
                })
            }
        }
    }
}

/** A decimal number set with Less and More around it, in place of a slider. */
@Composable
public fun MintDecimalStepperRow(
    title: String,
    value: Double,
    range: ClosedFloatingPointRange<Double>,
    step: Double,
    onChange: (Double) -> Unit,
    format: (Double) -> String,
    modifier: Modifier = Modifier,
    note: String? = null,
    tag: String = "stepper",
) {
    fun moved(by: Double): Double = (kotlin.math.round((value + by) / step) * step).coerceIn(range)
    MintLineRow(title, modifier, note) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            MintTextAction("-", { onChange(moved(-step)) }, Modifier.testTag("${tag}_less"), enabled = value > range.start + step / 2)
            MonoLabel(format(value), color = MintColors.Bone)
            MintTextAction("+", { onChange(moved(step)) }, Modifier.testTag("${tag}_more"), enabled = value < range.endInclusive - step / 2)
        }
    }
}

/** The PIN dots, [filled] of [length] drawn in the accent. */
@Composable
public fun MintPinDots(
    filled: Int,
    modifier: Modifier = Modifier,
    length: Int = 4,
) {
    val accent = LocalMintAccent.current
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        repeat(length) { index ->
            Box(
                Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .then(if (index < filled) Modifier.background(accent) else Modifier.border(1.dp, MintColors.Dim, CircleShape)),
            )
        }
    }
}

/** The PIN keypad: digits in three rows, a blank, zero and delete. The pad does not answer while [enabled] is false. */
@Composable
public fun MintPinKeypad(
    enabled: Boolean,
    onDigit: (Int) -> Unit,
    onBackspace: () -> Unit,
    deleteLabel: String,
    modifier: Modifier = Modifier,
) {
    val fonts = LocalMintFonts.current
    Column(
        modifier.alpha(if (enabled) 1f else 0.4f),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        for (row in listOf("123", "456", "789", " 0<")) {
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                for (key in row) {
                    Box(
                        Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .then(if (key == ' ') Modifier else Modifier.border(1.dp, MintColors.Line, CircleShape))
                            .then(
                                when (key) {
                                    ' ' -> Modifier
                                    '<' -> Modifier.clickable(enabled, onClickLabel = deleteLabel, role = Role.Button) { onBackspace() }
                                    else -> Modifier.clickable(enabled, role = Role.Button) { onDigit(key - '0') }
                                },
                            ).testTag(if (key == '<') "pin_backspace" else "pin_key_$key"),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (key != ' ') {
                            BasicText(
                                if (key == '<') "<" else key.toString(),
                                style = MintType.title(fonts).copy(color = MintColors.Bone, fontSize = 26.sp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A time of day, in minutes since midnight, set with Less and More on its hour and its minutes. */
@Composable
public fun MintTimeRow(
    title: String,
    minute: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    tag: String = "time",
) {
    val hour = minute / 60 % 24
    val mins = minute % 60
    MintLineRow(title, modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            MintTextAction("-", { onChange(((hour + 23) % 24) * 60 + mins) }, Modifier.testTag("${tag}_hour_less"))
            MonoLabel(hour.toString().padStart(2, '0'), color = MintColors.Bone)
            MintTextAction("+", { onChange(((hour + 1) % 24) * 60 + mins) }, Modifier.testTag("${tag}_hour_more"))
            MonoLabel(":", color = MintColors.Dim)
            MintTextAction("-", { onChange(hour * 60 + (mins + 55) % 60) }, Modifier.testTag("${tag}_min_less"))
            MonoLabel(mins.toString().padStart(2, '0'), color = MintColors.Bone)
            MintTextAction("+", { onChange(hour * 60 + (mins + 5) % 60) }, Modifier.testTag("${tag}_min_more"))
        }
    }
}
