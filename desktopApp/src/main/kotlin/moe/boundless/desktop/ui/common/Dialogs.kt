package moe.boundless.desktop.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dialog
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import moe.boundless.core.model.design.TextRole
import moe.boundless.desktop.ui.AccentButton
import moe.boundless.desktop.ui.BackHandler
import moe.boundless.desktop.ui.TextAction
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.panel.GlassSurface
import moe.boundless.kmp.ui.panel.GlassTile
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.panel

private const val SCRIM = 0.55f

/** The motion of a dialog: it fades up and settles in a little under 200 ms, and goes faster than it came. Pure, so a test pins it. */
internal object DialogMotion {
    const val ENTER_MILLIS = 200
    const val EXIT_MILLIS = 140
    const val FROM_SCALE = 0.95f
    const val RISE_DP = 8f

    /** The scale of the card at [progress] (0 hidden, 1 shown). */
    fun scaleAt(progress: Float): Float = FROM_SCALE + (1f - FROM_SCALE) * progress.coerceIn(0f, 1f)

    /** How far under its place the card sits at [progress], in dp. */
    fun offsetDp(progress: Float): Float = (1f - progress.coerceIn(0f, 1f)) * RISE_DP

    /** The dimming of the page behind at [progress]. */
    fun scrimAt(progress: Float): Float = SCRIM * progress.coerceIn(0f, 1f)
}

/**
 * The dialog of a page that has a [DialogLayer]: what it draws, kept current by the dialog that put it there. [content] is told
 * whether the dialog is still wanted; once it is not, the layer keeps drawing it while it fades out ([closing]).
 */
@Stable
internal class DialogEntry {
    var content: @Composable (visible: Boolean) -> Unit by mutableStateOf({ _ -> })
    var closing: Boolean by mutableStateOf(false)
}

/**
 * Where a pushed page draws its dialogs: over the whole page, the header and its back button included, so the dimming reaches the
 * edges. A dialog asked for where no layer is provided draws in place, over the part of the page it is called from.
 */
@Stable
internal class DialogLayer {
    private val entries = mutableStateListOf<DialogEntry>()

    fun add(entry: DialogEntry) {
        entries.add(entry)
    }

    fun remove(entry: DialogEntry) {
        entries.remove(entry)
    }

    /** Lets [entry] fade out, then takes it away. */
    fun close(entry: DialogEntry) {
        if (entry in entries) entry.closing = true
    }

    @Composable
    fun Draw() {
        for (entry in entries) {
            key(entry) {
                entry.content(!entry.closing)
                if (entry.closing) {
                    LaunchedEffect(entry) {
                        delay(DialogMotion.EXIT_MILLIS.toLong())
                        remove(entry)
                    }
                }
            }
        }
    }
}

/** The layer the dialogs of the page around are drawn in, or null where they draw in place. */
internal val LocalDialogLayer = staticCompositionLocalOf<DialogLayer?> { null }

/**
 * A question or a short form over the page, in a card of glass with everything behind it dimmed. Escape and a click outside both
 * close it. On a pushed page it covers the whole page; elsewhere it draws over the content around the call, so it covers the page
 * and nothing the window keeps outside it.
 */
@Composable
internal fun DialogHost(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 480.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val layer = LocalDialogLayer.current
    if (layer == null) {
        DialogScrim(true, onDismiss, modifier, maxWidth, content)
        return
    }
    // The entry is added while composing so the layer, which composes after the page, draws the dialog in the same frame: a field that
    // asks for the cursor as the dialog opens finds the field there.
    val entry = remember(layer) { DialogEntry().also { layer.add(it) } }
    DisposableEffect(layer, entry) { onDispose { layer.close(entry) } }
    entry.content = { visible -> DialogScrim(visible, onDismiss, modifier, maxWidth, content) }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun DialogScrim(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier,
    maxWidth: Dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(enabled = visible, onBack = onDismiss)
    val reduced = rememberReduceMotion()
    val shown = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(visible, reduced) {
        val to = if (visible) 1f else 0f
        if (reduced) {
            shown.snapTo(to)
        } else {
            val millis = if (visible) DialogMotion.ENTER_MILLIS else DialogMotion.EXIT_MILLIS
            shown.animateTo(to, tween(millis, easing = FastOutSlowInEasing))
        }
    }
    // The dialog is a modal: the focus starts inside it and Tab does not leave it for the page behind.
    val trap = remember { FocusRequester() }
    var inside by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        if (!inside) runCatching { trap.requestFocus() }
    }
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind { drawRect(Color.Black, alpha = DialogMotion.scrimAt(shown.value)) }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = visible,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        val panel = MaterialTheme.panel
        Box(
            modifier
                .graphicsLayer {
                    val p = shown.value
                    alpha = p
                    scaleX = DialogMotion.scaleAt(p)
                    scaleY = DialogMotion.scaleAt(p)
                    translationY = DialogMotion.offsetDp(p) * density
                }.widthIn(max = maxWidth)
                .padding(24.dp)
                .semantics { dialog() }
                .focusRequester(trap)
                .onFocusChanged { inside = it.hasFocus }
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup()
                .focusProperties { canFocus = false }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {}),
        ) {
            // Glass is see through, and a question over a busy page must stay readable, so the card sits on a solid ground of its own.
            Box(Modifier.matchParentSize().background(panel.surfaceSolid, panel.shapes.card))
            GlassSurface(Modifier.fillMaxWidth()) { Column(content = content) }
        }
    }
}

/** The title line of a dialog. */
@Composable
internal fun DialogTitle(text: String) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.panel.typography.style(TextRole.Title))
}

/** A line of explanation under the title, in the quiet ink. */
@Composable
internal fun DialogNote(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(text, modifier, style = MaterialTheme.panel.typography.style(TextRole.Body))
}

/** The row of buttons at the foot of a dialog, the main one last. */
@Composable
internal fun DialogActions(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** A yes or no. [destructive] paints the answer in the danger red for something that cannot be undone. */
@Composable
internal fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    cancelLabel: String = "Cancel",
) {
    DialogHost(onDismiss, maxWidth = 420.dp) {
        DialogTitle(title)
        Spacer(Modifier.height(8.dp))
        DialogNote(body)
        DialogActions {
            TextAction(cancelLabel, onDismiss)
            AccentButton(
                confirmLabel,
                {
                    onDismiss()
                    onConfirm()
                },
                destructive = destructive,
            )
        }
    }
}

/** A single line field in a glass tile, for the forms of dialogs. [onDone] runs on Enter. [focus] lets the dialog put the cursor in the field. */
@Composable
internal fun DialogTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onDone: () -> Unit = {},
    focus: FocusRequester? = null,
) {
    val panel = MaterialTheme.panel
    val focusing = if (focus != null) Modifier.focusRequester(focus) else Modifier
    GlassTile(modifier.fillMaxWidth(), radius = PanelRadius.Button, padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = true,
            textStyle = panel.typography.style(TextRole.Body).copy(color = panel.text),
            cursorBrush = SolidColor(panel.accent.tint),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier.fillMaxWidth().then(focusing).semantics { contentDescription = placeholder },
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) Text(placeholder, style = panel.typography.style(TextRole.Body))
                    inner()
                }
            },
        )
    }
}
