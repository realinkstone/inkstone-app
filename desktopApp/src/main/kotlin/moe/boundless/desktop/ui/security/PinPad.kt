package moe.boundless.desktop.ui.security

import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type

private val DigitKeys: Map<Key, Int> =
    mapOf(
        Key.Zero to 0,
        Key.One to 1,
        Key.Two to 2,
        Key.Three to 3,
        Key.Four to 4,
        Key.Five to 5,
        Key.Six to 6,
        Key.Seven to 7,
        Key.Eight to 8,
        Key.Nine to 9,
        Key.NumPad0 to 0,
        Key.NumPad1 to 1,
        Key.NumPad2 to 2,
        Key.NumPad3 to 3,
        Key.NumPad4 to 4,
        Key.NumPad5 to 5,
        Key.NumPad6 to 6,
        Key.NumPad7 to 7,
        Key.NumPad8 to 8,
        Key.NumPad9 to 9,
    )

/** The keyboard for a PIN pad: the digit keys and the numpad type a digit, Backspace deletes one. */
internal fun Modifier.pinKeys(
    enabled: Boolean,
    onDigit: (Int) -> Unit,
    onBackspace: () -> Unit,
): Modifier =
    onKeyEvent { event ->
        if (!enabled || event.type != KeyEventType.KeyDown) return@onKeyEvent false
        val digit = DigitKeys[event.key]
        when {
            digit != null -> {
                onDigit(digit)
                true
            }

            event.key == Key.Backspace || event.key == Key.Delete -> {
                onBackspace()
                true
            }

            else -> {
                false
            }
        }
    }

/** Takes the focus while [active] and types a PIN from the keyboard: the digit keys and the numpad, Backspace deletes one. */
@Composable
internal fun Modifier.pinTyping(
    active: Boolean,
    onDigit: (Int) -> Unit,
    onBackspace: () -> Unit,
): Modifier {
    val focus = remember { FocusRequester() }
    LaunchedEffect(active) { if (active) runCatching { focus.requestFocus() } }
    return focusRequester(focus).pinKeys(active, onDigit, onBackspace).focusable()
}
