package moe.boundless.ui.mint

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/** From this width on a sheet is a centred panel and not a sheet from the foot of the screen. */
private val WideWindow = 600.dp

/** The widest a sheet or a panel gets. */
private val PanelWidth = 520.dp
private val DialogWidth = 420.dp
private const val SHEET_SHARE = 0.88f
private const val PANEL_SHARE = 0.9f
private const val DIALOG_HEIGHT_SHARE = 0.9f
private const val SLIDE_MS = 320

/**
 * A sheet over the app: from the foot of a phone, a centred panel on a wide window. A solid surface on a dimmed screen, a hairline for
 * its edge, no glass, no blur. The title sits in mono at the start of the header and [doneLabel] closes it from the end; a tap on the
 * dimmed screen, back and Escape close it too. [headerActions] takes the place of [doneLabel] when a sheet needs its own words at the end
 * of the header (Cancel and Save). [content] scrolls when it is taller than the window allows; with [scrolls] off it fills the sheet
 * at its tallest and scrolls itself (a lazy list).
 */
@Composable
public fun MintSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    doneLabel: String? = null,
    animate: Boolean = true,
    headerActions: (@Composable RowScope.() -> Unit)? = null,
    scrolls: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = overlayProperties()) {
        Frame(onDismiss, animate) { wide, maxWidth, maxHeight ->
            val shape = if (wide) RoundedCornerShape(4.dp) else RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)
            Column(
                modifier
                    .width(if (wide) minOf(PanelWidth, maxWidth * PANEL_SHARE) else maxWidth)
                    .then(if (scrolls) Modifier.heightIn(max = maxHeight * SHEET_SHARE) else Modifier.height(maxHeight * SHEET_SHARE))
                    .clip(shape)
                    .background(MintColors.Surface)
                    .border(MintMetrics.Hairline, MintColors.Line, shape)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .imePadding(),
            ) {
                if (title != null || doneLabel != null || headerActions != null) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = MintMetrics.Gutter, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (title != null) MonoLabel(title, Modifier.weight(1f).semantics { heading() }, MintColors.Bone)
                        if (title == null) Box(Modifier.weight(1f))
                        if (headerActions != null) {
                            headerActions()
                        } else if (doneLabel != null) {
                            MintTextAction(doneLabel, onDismiss, tone = MintTone.Accent)
                        }
                    }
                    Hairline()
                }
                Column(
                    Modifier
                        .weight(1f, fill = !scrolls)
                        .then(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                        .padding(horizontal = MintMetrics.Gutter)
                        .navigationBarsPadding()
                        .padding(bottom = 12.dp),
                    content = content,
                )
            }
        }
    }
}

/**
 * A question or a form in a centred panel: the [title] in heavy type, the [message] under it, [content] if it has a form, and the
 * [actions] along the foot, each a [MintTextAction]. The dimmed screen, back and Escape cancel.
 */
@Composable
public fun MintDialog(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    message: String? = null,
    animate: Boolean = true,
    content: @Composable ColumnScope.() -> Unit = {},
    actions: @Composable RowScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = overlayProperties()) {
        Frame(onDismiss, animate, centred = true) { _, maxWidth, maxHeight ->
            val fonts = LocalMintFonts.current
            val shape = RoundedCornerShape(4.dp)
            Column(
                modifier
                    .width(minOf(DialogWidth, maxWidth * PANEL_SHARE))
                    .heightIn(max = maxHeight * DIALOG_HEIGHT_SHARE)
                    .clip(shape)
                    .background(MintColors.Surface)
                    .border(MintMetrics.Hairline, MintColors.Line, shape)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .imePadding()
                    .padding(start = 22.dp, top = 22.dp, end = 14.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BasicText(
                    title,
                    Modifier.padding(end = 8.dp).semantics { heading() },
                    style = MintType.title(fonts).copy(fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, lineHeight = 24.sp),
                )
                // The words and the form scroll when the panel meets the screen's height (large text, landscape); the actions stay in reach.
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (message != null) BasicText(message, style = MintType.body(fonts))
                    content()
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End), content = actions)
            }
        }
    }
}

/**
 * The dimmed screen and the panel's place on it: the foot when it is a sheet on a narrow window, the middle otherwise. It rises into
 * place and fades in, unless [animate] is off.
 */
@Composable
private fun Frame(
    onDismiss: () -> Unit,
    animate: Boolean,
    centred: Boolean = false,
    panel: @Composable BoxScope.(wide: Boolean, maxWidth: Dp, maxHeight: Dp) -> Unit,
) {
    val dismiss by rememberUpdatedState(onDismiss)
    var shown by remember { mutableStateOf(!animate) }
    LaunchedEffect(Unit) { shown = true }
    val progress by animateFloatAsState(if (shown) 1f else 0f, tween(if (animate) SLIDE_MS else 0, easing = MintMotion.Ease))
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = progress }
            .background(MintColors.Scrim)
            .pointerInput(Unit) { detectTapGestures { dismiss() } },
    ) {
        val wide = maxWidth >= WideWindow
        val middle = wide || centred
        val limitWidth = maxWidth
        val limitHeight = maxHeight
        Box(
            Modifier
                .align(if (middle) Alignment.Center else Alignment.BottomCenter)
                .graphicsLayer { translationY = (1f - progress) * 40.dp.toPx() },
            contentAlignment = Alignment.Center,
        ) {
            panel(wide, limitWidth, limitHeight)
        }
    }
}
