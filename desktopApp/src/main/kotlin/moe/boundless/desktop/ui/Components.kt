package moe.boundless.desktop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.PointerMatcher
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.onClick
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import moe.boundless.core.model.design.AccentPalette
import moe.boundless.core.model.design.Argb
import moe.boundless.core.model.design.StatusTones
import moe.boundless.core.model.design.TextRole
import moe.boundless.desktop.ui.common.FitLabel
import moe.boundless.desktop.ui.common.Tip
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.desktop.ui.shell.Motion
import moe.boundless.kmp.ui.panel.GlassFills
import moe.boundless.kmp.ui.panel.GlassPane
import moe.boundless.kmp.ui.panel.GradientButton
import moe.boundless.kmp.ui.panel.SecondaryTextButton
import moe.boundless.kmp.ui.panel.glassFill
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PanelRadius
import moe.boundless.kmp.ui.theme.panel

/** Shows a short sentence to the reader and lets it go. Provided by the window. */
internal val LocalNotices = staticCompositionLocalOf<(String) -> Unit> { {} }

private const val HOVER_WASH = 0.07f
private val FOCUS_RING = 2.dp
private const val FOCUS_RING_ALPHA = 0.85f
private const val NOTICE_MILLIS = 3_500L

/** A row, tile or cover that takes a click: the hand cursor, a hover wash that eases in, a focus ring and an optional right click. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.interactive(
    onClick: () -> Unit,
    shape: Shape = MaterialTheme.panel.shapes.button,
    role: Role = Role.Button,
    onSecondaryClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    pressScale: Float = 1f,
): Modifier {
    val panel = MaterialTheme.panel
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val pressed by source.collectIsPressedAsState()
    val wash by animateFloatAsState(if (hovered && enabled) HOVER_WASH else 0f, tween(Motion.HOVER_MS), label = "hoverWash")
    val scale by animateFloatAsState(if (pressed && enabled) pressScale else 1f, tween(Motion.HOVER_MS), label = "pressScale")
    return this
        .then(
            if (pressScale < 1f) {
                Modifier.graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
            } else {
                Modifier
            },
        ).clip(shape)
        .drawBehind { if (wash > 0f) drawRect(panel.text.copy(alpha = wash)) }
        .hoverable(source, enabled)
        .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
        .focusRing(source, shape)
        .then(
            if (onSecondaryClick != null) {
                Modifier.onClick(matcher = PointerMatcher.mouse(PointerButton.Secondary), onClick = onSecondaryClick)
            } else {
                Modifier
            },
        ).clickable(interactionSource = source, indication = null, enabled = enabled, role = role, onClick = onClick)
}

/**
 * A ring in the accent around a part the keyboard has reached, so Tab shows where it is. A click does not draw it: the ring is for
 * the keyboard, as it is in the browser.
 */
@Composable
internal fun Modifier.focusRing(
    source: InteractionSource,
    shape: Shape,
): Modifier {
    val focused by source.collectIsFocusedAsState()
    val input = LocalInputModeManager.current
    val ring =
        MaterialTheme.panel.accent.tint
            .copy(alpha = FOCUS_RING_ALPHA)
    // Read while drawing, so a key press or a click that changes the input mode redraws the ring and recomposes nothing: a
    // recomposition in the middle of a press would restart the click that is being made.
    return this.drawWithContent {
        drawContent()
        if (focused && input.inputMode == InputMode.Keyboard) {
            val outline = shape.createOutline(size, layoutDirection, this)
            drawPath(Path().apply { addOutline(outline) }, ring, style = Stroke(FOCUS_RING.toPx()))
        }
    }
}

/** The small capital label over a group. */
@Composable
internal fun Eyebrow(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text.uppercase(),
        modifier.semantics { heading() }.padding(start = 4.dp, bottom = Dimens.eyebrowGap),
        style = MaterialTheme.panel.typography.style(TextRole.Caps),
    )
}

/** The title of a page with an optional line under it and room for actions on the right. */
@Composable
internal fun PageHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: @Composable () -> Unit = {},
) {
    val type = MaterialTheme.panel.typography
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            FitLabel(title, Modifier.semantics { heading() }, style = type.style(TextRole.H1))

            if (subtitle != null) Text(subtitle, style = type.style(TextRole.Meta), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        actions()
    }
}

/** A round glass button with an icon and a label for the screen reader. [selected] fills it with the accent. */
@Composable
internal fun RoundButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    /** 0 to 1: fades the glass fill by its own colors, never by a layer. */
    visibility: Float = 1f,
) {
    val theme = MaterialTheme.panel
    val ink = (if (selected) Color(GlassFills.ink(theme.look)) else theme.text).copy(alpha = visibility)
    HoverTip(description) {
        Box(
            modifier
                .size(40.dp)
                .glassFill(
                    theme,
                    PanelRadius.Pill,
                    neutral = !selected,
                    oval = true,
                    visibility = if (enabled) visibility else minOf(visibility, GlassFills.DISABLED_VISIBILITY),
                ).interactive(onClick, CircleShape, enabled = enabled, pressScale = ROUND_PRESS_SCALE)
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(20.dp), tint = if (enabled) ink else theme.textMuted.copy(alpha = visibility))
        }
    }
}

private const val ROUND_PRESS_SCALE = 0.92f

/** The accent used for a button that cannot be undone. */
private val Danger: AccentPalette =
    StatusTones.DANGER_RED.let { red ->
        AccentPalette("danger", "Danger", red, listOf(Argb.BLACK, red, red, red), listOf(red, red), Argb.WHITE)
    }

/** The main button of a screen or a question: the accent in glass, or the danger red when [destructive]. */
@Composable
internal fun AccentButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
) {
    GradientButton(text, onClick, modifier, accent = if (destructive) Danger else null, enabled = enabled)
}

/** A quiet button beside a main one. */
@Composable
internal fun TextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    SecondaryTextButton(text, onClick, modifier, dense = true, enabled = enabled)
}

/** The spinner, in the accent. */
@Composable
internal fun AppSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
) {
    CircularProgressIndicator(modifier.size(size), color = MaterialTheme.panel.accent.tint, strokeWidth = 2.5.dp)
}

/** A centered block for a screen with nothing to show: an icon, what is going on and, when it helps, the one thing to do. */
@Composable
internal fun EmptyBlock(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val panel = MaterialTheme.panel
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, Modifier.size(44.dp), tint = panel.textMuted)
        Spacer(Modifier.height(16.dp))
        Text(title, style = panel.typography.style(TextRole.Title), textAlign = TextAlign.Center)
        if (body.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(body, Modifier.widthIn(max = 420.dp), style = panel.typography.style(TextRole.Body), textAlign = TextAlign.Center)
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            AccentButton(actionLabel, onAction)
        }
    }
}

/** The line a notice shows, newest first, and for how long it stays. Provided to the window by [NoticeHost]. */
@Stable
internal class Notices {
    var message by mutableStateOf<String?>(null)
        private set
    internal var serial by mutableIntStateOf(0)
        private set

    /** Shows [text] in place of any notice on screen. */
    fun show(text: String) {
        message = text
        serial++
    }

    internal fun clear() {
        message = null
    }
}

/** The notice at the foot of the window, in a pane of glass. It goes by itself after a few seconds. */
@Composable
internal fun NoticeHost(
    notices: Notices,
    modifier: Modifier = Modifier,
) {
    val panel = MaterialTheme.panel
    LaunchedEffect(notices.serial) {
        if (notices.message == null) return@LaunchedEffect
        delay(NOTICE_MILLIS)
        notices.clear()
    }
    val live = notices.message
    // The last line stays for the length of the fade out, after the holder has let go of it.
    val last = remember { arrayOf("") }
    if (live != null) last[0] = live
    val text = last[0]
    val still = LocalReduceMotion.current
    Box(modifier.padding(24.dp)) {
        AnimatedVisibility(
            visible = live != null,
            enter =
                if (still) {
                    EnterTransition.None
                } else {
                    fadeIn(tween(NOTICE_IN_MILLIS)) +
                        slideInVertically(tween(NOTICE_IN_MILLIS)) { it / 2 }
                },
            exit =
                if (still) {
                    ExitTransition.None
                } else {
                    fadeOut(tween(NOTICE_OUT_MILLIS)) +
                        slideOutVertically(tween(NOTICE_OUT_MILLIS)) { it / 4 }
                },
        ) {
            // Drawn in Inkstone's own look: a tile with a hairline and a seal dot, on the window's light or dark.
            app.inkstone.ui.ink.InkTheme(dark = panel.background.luminance() < 0.5f) {
                val ink = app.inkstone.ui.ink.Ink.colors
                Row(
                    Modifier
                        .widthIn(max = 520.dp)
                        .clip(app.inkstone.ui.ink.InkShapes.Pill)
                        .background(ink.tile)
                        .border(1.dp, ink.hairline, app.inkstone.ui.ink.InkShapes.Pill)
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                        .semantics {
                            contentDescription = text
                            liveRegion = LiveRegionMode.Polite
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(ink.seal))
                    Spacer(Modifier.width(10.dp))
                    androidx.compose.foundation.text
                        .BasicText(
                            text,
                            style =
                                app.inkstone.ui.ink.InkText
                                    .small()
                                    .copy(color = ink.ink),
                        )
                }
            }
        }
    }
}

private const val NOTICE_IN_MILLIS = 220
private const val NOTICE_OUT_MILLIS = 160

/** Whether the window shows tooltips. The window turns them on; a test that draws a page alone has none, so no popup joins its tree. */
internal val LocalTooltips = staticCompositionLocalOf { false }

/**
 * [content] with a tooltip of [text] where the window shows them, and just [content] where it does not. A tip that [enabled] is false
 * never shows, for a control whose label is already on screen (a sidebar row with its name beside the icon).
 */
@Composable
internal fun HoverTip(
    text: String,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (LocalTooltips.current) Tip(text, Modifier, enabled, content) else content()
}
