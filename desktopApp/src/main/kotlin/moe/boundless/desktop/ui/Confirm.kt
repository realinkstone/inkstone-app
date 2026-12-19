package moe.boundless.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.dialog
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.ui.panel.GlassSurface
import moe.boundless.kmp.ui.theme.panel

/** A question put to the reader before something that cannot be undone. */
internal class ConfirmRequest(
    val title: String,
    val body: String,
    val confirmLabel: String,
    val onConfirm: () -> Unit,
)

/** Asks the reader: the title, what will happen, the confirming word, then what to do when they agree. Provided by the window. */
internal val LocalConfirm = staticCompositionLocalOf<(String, String, String, () -> Unit) -> Unit> { { _, _, _, _ -> } }

/** The question over the whole window in a card of glass, dimming everything behind it. Escape and a click outside both say no. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ConfirmOverlay(
    request: ConfirmRequest,
    onDismiss: () -> Unit,
) {
    val panel = MaterialTheme.panel
    BackHandler(onBack = onDismiss)
    // A modal: the focus starts inside the card and Tab does not leave it for the page behind.
    val trap = remember { FocusRequester() }
    var inside by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (!inside) runCatching { trap.requestFocus() }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = SCRIM))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            Modifier
                .widthIn(max = 400.dp)
                .padding(24.dp)
                .semantics { dialog() }
                .focusRequester(trap)
                .onFocusChanged { inside = it.hasFocus }
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup()
                .focusProperties { canFocus = false }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {}),
        ) {
            Column {
                Text(request.title, style = panel.typography.style(TextRole.Title))
                Spacer(Modifier.height(8.dp))
                Text(request.body, style = panel.typography.style(TextRole.Body))
                Spacer(Modifier.height(20.dp))
                Row(
                    Modifier.align(Alignment.End),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextAction("Cancel", onDismiss)
                    AccentButton(
                        request.confirmLabel,
                        {
                            onDismiss()
                            request.onConfirm()
                        },
                        destructive = true,
                    )
                }
            }
        }
    }
}

private const val SCRIM = 0.55f
