package app.inkstone.ui.ink

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first

/** Shapes and spacing: pills for actions, 18 for cards, 12 for covers, a 4 point grid. */
public object InkShapes {
    public val Pill: RoundedCornerShape = RoundedCornerShape(percent = 50)
    public val Card: RoundedCornerShape = RoundedCornerShape(18.dp)
    public val Cover: RoundedCornerShape = RoundedCornerShape(12.dp)
    public val Tile: RoundedCornerShape = RoundedCornerShape(10.dp)
}

public object InkSpace {
    public val Gutter: Dp = 20.dp
    public val Gap: Dp = 12.dp
    public val Section: Dp = 36.dp
}

/**
 * The Inkstone mark: the ink drop and the vermilion seal on it, drawn to the height of its box. The drop takes the page's ink,
 * as on the website: sumi on paper, paper cream on the dark. Pass [drop] when the mark sits on a tile of the other colour.
 */
@Composable
public fun InkMark(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    drop: Color = if (Ink.colors.isDark) Ink.colors.drop else Ink.colors.ink,
) {
    val path = remember { PathParser().parsePathString(INK_DROP).toPath() }
    Canvas(modifier.size(width = size * (36f / 46f), height = size)) {
        val k = this.size.height / 46f
        scale(k, k, Offset.Zero) {
            translate(-17f, -11f) {
                drawPath(path, drop)
                drawCircle(InkPalette.Light.seal, radius = 9f, center = Offset(44f, 46f))
            }
        }
    }
}

private const val INK_DROP = "M32 11C21 26 17 35 17 42A15 15 0 1 0 47 42C47 35 43 26 32 11Z"

/** The small capitals label: "EXTENSIONS", "CONTINUE". */
@Composable
public fun InkKicker(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Ink.colors.muted,
) {
    BasicText(text.uppercase(), modifier, style = InkText.kicker().copy(color = color), maxLines = 1)
}

/** A serif headline whose last words [seal] are set italic in the seal colour: "Your" + "library.". */
@Composable
public fun InkHeadline(
    lead: String,
    seal: String = "",
    modifier: Modifier = Modifier,
    size: Int = 44,
) {
    val italic = InkText.italicSeal()
    BasicText(
        buildAnnotatedString {
            append(lead)
            if (seal.isNotEmpty()) {
                if (lead.isNotEmpty()) append(' ')
                withStyle(italic) { append(seal) }
            }
        },
        modifier.semantics { heading() },
        style = InkText.display(size),
    )
}

/** A line icon tinted like the words beside it. */
@Composable
public fun InkIcon(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = Ink.colors.ink,
    size: Dp = 22.dp,
    description: String? = null,
) {
    androidx.compose.foundation.Image(
        icon,
        contentDescription = description,
        modifier = modifier.size(size),
        colorFilter = ColorFilter.tint(tint),
    )
}

public enum class InkButtonKind { Seal, Ghost, Quiet }

/**
 * A pill button. [InkButtonKind.Seal] is the one action that matters on a screen (seal fill), [InkButtonKind.Ghost] a tile with a
 * hairline, [InkButtonKind.Quiet] words only.
 */
@Composable
public fun InkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: InkButtonKind = InkButtonKind.Seal,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val c = Ink.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val (fill, words, edge) =
        when (kind) {
            InkButtonKind.Seal -> if (enabled) Triple(c.seal, c.onSeal, Color.Transparent) else Triple(c.tileHover, c.ink, c.hairline)
            InkButtonKind.Ghost -> Triple(if (pressed) c.tileHover else c.tile, c.ink, c.hairline)
            InkButtonKind.Quiet -> Triple(if (pressed) c.tileHover else Color.Transparent, c.ink, Color.Transparent)
        }
    val shownFill by androidx.compose.animation.animateColorAsState(
        if (kind == InkButtonKind.Seal && pressed) fill.copy(alpha = 0.86f) else fill,
        InkMotion.standard(InkMotion.SHORT),
        label = "button",
    )
    Row(
        modifier
            .inkPressScale(source, 0.96f)
            .defaultMinSize(minHeight = 46.dp)
            .clip(InkShapes.Pill)
            .background(shownFill)
            .border(1.dp, edge, InkShapes.Pill)
            .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) InkIcon(icon, tint = words.copy(alpha = if (enabled) 1f else 0.4f), size = 18.dp)
        BasicText(text, style = InkText.action().copy(color = words.copy(alpha = if (enabled) 1f else 0.4f)), maxLines = 1)
    }
}

/** A round icon button on a tile. */
@Composable
public fun InkIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Ink.colors.ink,
) {
    Box(
        modifier
            .size(44.dp)
            .clip(CircleShape)
            .inkClickable(role = Role.Button, scale = 0.88f, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { InkIcon(icon, tint = tint, size = 22.dp) }
}

/**
 * Pill tabs, like the website's: the chosen one is an ink pill, the others words on the page. Scrolls sideways when it must, and
 * brings the chosen one into view when it sits past the edge.
 */
@Composable
public fun InkPillTabs(
    items: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = InkSpace.Gutter),
) {
    val c = Ink.colors
    val scroll = rememberScrollState()
    val spans = remember { HashMap<Int, IntRange>() }
    val edge = with(LocalDensity.current) { InkSpace.Gutter.roundToPx() }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(selected, items.size) {
        val view = snapshotFlow { scroll.viewportSize }.first { it > 0 }
        val span = spans[selected]
        if (span != null) {
            val target =
                when {
                    // Spans are measured inside the row's padding, so the gutter counts once on each side.
                    span.last + 2 * edge > scroll.value + view -> span.last + 2 * edge - view

                    span.first < scroll.value -> span.first

                    else -> null
                }?.coerceIn(0, scroll.maxValue)
            if (target != null) {
                if (first) {
                    scroll.scrollTo(target)
                } else {
                    scroll.animateScrollTo(target, InkMotion.standard())
                }
            }
        }
        first = false
    }
    Row(
        modifier.horizontalScroll(scroll).padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items.forEachIndexed { index, label ->
            val on = index == selected
            val fill by androidx.compose.animation.animateColorAsState(if (on) c.ink else c.tile, InkMotion.standard(), label = "pill")
            val words by androidx.compose.animation.animateColorAsState(
                if (on) c.paper else c.text,
                InkMotion.standard(),
                label = "pillText",
            )
            val edge by androidx.compose.animation.animateColorAsState(
                if (on) Color.Transparent else c.hairline,
                InkMotion.standard(),
                label = "pillEdge",
            )
            BasicText(
                label,
                Modifier
                    .onPlaced {
                        spans[index] =
                            it
                                .positionInParent()
                                .x
                                .toInt()
                                .let { x -> x..(x + it.size.width) }
                    }.inkClickable(role = Role.Tab, scale = 0.94f) { onSelect(index) }
                    .clip(InkShapes.Pill)
                    .background(fill)
                    .border(1.dp, edge, InkShapes.Pill)
                    .semantics { this.selected = on }
                    .padding(horizontal = 16.dp, vertical = 11.dp),
                style = InkText.action().copy(color = words),
                maxLines = 1,
            )
        }
    }
}

/** A card on the page: tile fill, hairline edge, 18 corners. Clickable when [onClick] is given. */
@Composable
public fun InkCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(16.dp),
    content: @Composable () -> Unit,
) {
    val c = Ink.colors
    Box(
        modifier
            .let { if (onClick != null) it.inkClickable(scale = 0.98f, onClick = onClick) else it }
            .clip(InkShapes.Card)
            .background(c.tile)
            .border(1.dp, c.hairline, InkShapes.Card)
            .padding(padding),
    ) { content() }
}

/** The page's hairline. */
@Composable
public fun InkRule(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Ink.colors.hairline))
}

/**
 * A rounded search box, also used for any one line of text with [icon] at its start. It keeps its own text, so a key typed while the screen catches up is never lost: an incoming [value]
 * that is one of the box's own recent texts is an echo and is ignored; any other value (a clear, a recent search, a filled-in
 * link) replaces the text. [onSearch] runs on Enter. [secure] hides the text, for a password, and drops the magnifier.
 */
@Composable
public fun InkSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
    onSearch: ((String) -> Unit)? = null,
    secure: Boolean = false,
    icon: ImageVector? = InkIcons.Search,
) {
    val c = Ink.colors
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val echoes = remember { ArrayDeque<String>() }
    var seen by remember { mutableStateOf(value) }
    if (value != seen) {
        seen = value
        if (value != field.text && value !in echoes) {
            echoes.clear()
            field = TextFieldValue(value, TextRange(value.length))
        }
    }
    val change: (TextFieldValue) -> Unit = { next ->
        val changed = next.text != field.text
        field = next
        if (changed) {
            echoes.addLast(next.text)
            while (echoes.size > ECHOES) echoes.removeFirst()
            onValueChange(next.text)
        }
    }
    Row(
        modifier
            .height(48.dp)
            .clip(InkShapes.Pill)
            .background(c.tile)
            .border(1.dp, c.hairline, InkShapes.Pill)
            .padding(start = 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!secure && icon != null) {
            InkIcon(icon, tint = c.muted, size = 18.dp)
            Spacer(Modifier.width(10.dp))
        }
        Box(Modifier.weight(1f)) {
            if (field.text.isEmpty()) BasicText(hint, style = InkText.body().copy(color = c.muted), maxLines = 1)
            BasicTextField(
                field,
                change,
                singleLine = true,
                textStyle = InkText.body().copy(color = c.ink),
                cursorBrush = SolidColor(c.seal),
                visualTransformation = if (secure) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions =
                    KeyboardOptions(
                        keyboardType = if (secure) KeyboardType.Password else KeyboardType.Text,
                        imeAction = if (onSearch != null) ImeAction.Search else ImeAction.Done,
                        autoCorrectEnabled = !secure && onSearch == null,
                    ),
                keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke(field.text) }, onDone = { onSearch?.invoke(field.text) }),
                modifier =
                    Modifier.fillMaxWidth().onPreviewKeyEvent { e ->
                        // A desktop keyboard's Enter does not always arrive as an IME action.
                        if (onSearch != null && e.type == KeyEventType.KeyDown && (e.key == Key.Enter || e.key == Key.NumPadEnter)) {
                            onSearch(field.text)
                            true
                        } else {
                            false
                        }
                    },
            )
        }
        if (field.text.isNotEmpty()) {
            InkIconButton(InkIcons.Close, "Clear", { change(TextFieldValue("")) }, tint = c.muted)
        }
        if (trailing != null) trailing()
    }
}

private const val ECHOES = 32

/** A chip: a round picture (or initials) and a name, on a pill. Used for sources, as on the website's home page. */
@Composable
public fun InkChip(
    label: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    leading: @Composable (() -> Unit)? = null,
) {
    val c = Ink.colors
    Row(
        modifier
            .height(40.dp)
            .clip(InkShapes.Pill)
            .background(if (selected) c.wash else c.tile)
            .border(1.dp, if (selected) c.seal else c.hairline, InkShapes.Pill)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(start = if (leading != null) 5.dp else 14.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (leading != null) Box(Modifier.size(30.dp).clip(CircleShape), contentAlignment = Alignment.Center) { leading() }
        BasicText(
            label,
            style = InkText.action().copy(color = if (selected) c.seal else c.ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Two letters on a tile, for a source or title with no picture. */
@Composable
public fun InkInitials(
    name: String,
    modifier: Modifier = Modifier,
) {
    val c = Ink.colors
    val letters =
        name
            .split(' ', '-', '_')
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.take(1) }
            .uppercase()
    Box(modifier.background(c.tileHover), contentAlignment = Alignment.Center) {
        BasicText(letters.ifEmpty { "·" }, style = InkText.kicker().copy(color = c.text))
    }
}

/** The stat strip of the website: serif figures over mono labels, hairlines between, the first figure in the seal. */
@Composable
public fun InkStatStrip(
    stats: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
) {
    val c = Ink.colors
    Row(modifier.fillMaxWidth()) {
        stats.forEachIndexed { index, (figure, label) ->
            Row(Modifier.weight(1f)) {
                Box(Modifier.width(1.dp).height(56.dp).background(c.hairline))
                Column(Modifier.padding(start = 12.dp)) {
                    BasicText(figure, style = InkText.figure(30).copy(color = if (index == 0) c.seal else c.ink), maxLines = 1)
                    Spacer(Modifier.height(6.dp))
                    InkKicker(label)
                }
            }
        }
    }
}

/**
 * A page head: kicker, serif headline with its seal word, an optional line under it and actions on the right. [gutter] is the
 * side margin; pass zero when the list around it already has one.
 */
@Composable
public fun InkPageHead(
    kicker: String,
    lead: String,
    seal: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    gutter: Dp = InkSpace.Gutter,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(modifier.fillMaxWidth().padding(horizontal = gutter)) {
        // As tall as an icon button with or without actions, so every page's head sits at the same height.
        Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            InkKicker(kicker, Modifier.weight(1f))
            actions()
        }
        Spacer(Modifier.height(4.dp))
        InkHeadline(lead, seal)
        if (note != null) {
            Spacer(Modifier.height(8.dp))
            BasicText(note, style = InkText.body())
        }
    }
}

/** What an empty page says: a mark, a serif line, a sentence and an action. */
@Composable
public fun InkEmpty(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    val c = Ink.colors
    Column(modifier.fillMaxWidth().padding(InkSpace.Gutter), horizontalAlignment = Alignment.CenterHorizontally) {
        // On the light page the mark sits on an ink disc in paper cream, like the app icon.
        Box(
            Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(if (c.isDark) c.tile else c.ink)
                .border(1.dp, c.hairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) { InkMark(size = 40.dp, drop = c.drop) }
        Spacer(Modifier.height(18.dp))
        BasicText(
            title,
            Modifier.widthIn(max = 440.dp),
            style = InkText.heading(28).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
            maxLines = 2,
        )
        Spacer(Modifier.height(8.dp))
        BasicText(
            body,
            Modifier.widthIn(max = 440.dp),
            style = InkText.body().copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
        )
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            InkButton(action, onAction)
        }
    }
}

/** A row in a list: an optional leading slot, a title, a line under it, a trailing slot, a hairline below. */
@Composable
public fun InkRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    leading: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .let { if (onClick != null) it.inkClickable(scale = 1f, onClick = onClick) else it }
                .padding(horizontal = InkSpace.Gutter, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (leading != null) leading()
            Column(Modifier.weight(1f)) {
                BasicText(title, style = InkText.title(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!subtitle.isNullOrEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    BasicText(subtitle, style = InkText.small(), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (trailing != null) trailing()
        }
        InkRule(Modifier.padding(start = InkSpace.Gutter))
    }
}

/** A switch: an ink track with a paper knob, the seal when on. */
@Composable
public fun InkSwitch(
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Ink.colors
    val travel by androidx.compose.animation.core
        .animateDpAsState(if (checked) 18.dp else 0.dp, InkMotion.press(), label = "knob")
    val track by androidx.compose.animation.animateColorAsState(if (checked) c.seal else c.tileHover, InkMotion.standard(), label = "track")
    val edge by androidx.compose.animation.animateColorAsState(
        if (checked) Color.Transparent else c.hairline,
        InkMotion.standard(),
        label = "edge",
    )
    val knob by androidx.compose.animation.animateColorAsState(
        if (checked) c.onSeal else c.ink.copy(alpha = 0.55f),
        InkMotion.standard(),
        label = "knobColor",
    )
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val stretch by androidx.compose.animation.core
        .animateDpAsState(if (pressed) 4.dp else 0.dp, InkMotion.press(), label = "stretch")
    Box(
        modifier
            .size(width = 46.dp, height = 28.dp)
            .clip(InkShapes.Pill)
            .background(track)
            .border(1.dp, edge, InkShapes.Pill)
            .clickable(source, indication = null, role = Role.Switch) { onChange(!checked) }
            .semantics { selected = checked }
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        // The knob glides across and widens a little under the finger, toward the side it is going.
        Box(
            Modifier
                .offset(x = travel - if (checked) stretch else 0.dp)
                .size(width = 22.dp + stretch, height = 22.dp)
                .clip(InkShapes.Pill)
                .background(knob),
        )
    }
}
