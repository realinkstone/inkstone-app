package moe.boundless.desktop.ui.common

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.boundless.desktop.ui.AccentButton
import moe.boundless.desktop.ui.TextAction

/**
 * A question with a form in it: the [title], an optional [note], the fields in [content], and Cancel beside the confirming word.
 * The answer is held (greyed) while [enabled] is false, so a form that is not filled in cannot be sent. Escape and a click outside
 * both close it. [destructive] paints the answer in the danger red.
 */
@Composable
internal fun FormDialog(
    title: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
    enabled: Boolean = true,
    destructive: Boolean = false,
    maxWidth: Dp = 480.dp,
    cancelLabel: String = "Cancel",
    content: @Composable ColumnScope.() -> Unit,
) {
    DialogHost(onDismiss, modifier, maxWidth) {
        DialogTitle(title)
        Spacer(Modifier.height(8.dp))
        if (note != null) {
            DialogNote(note)
            Spacer(Modifier.height(12.dp))
        }
        content()
        DialogActions {
            TextAction(cancelLabel, onDismiss)
            AccentButton(confirm, onConfirm, enabled = enabled, destructive = destructive)
        }
    }
}
