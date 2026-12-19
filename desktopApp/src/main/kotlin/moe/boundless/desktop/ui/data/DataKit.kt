package moe.boundless.desktop.ui.data

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.design.TextRole
import moe.boundless.desktop.ui.AppSpinner
import moe.boundless.desktop.ui.Eyebrow
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.common.ColumnScrollbar
import moe.boundless.desktop.ui.common.FitLabel
import moe.boundless.desktop.ui.common.Tip
import moe.boundless.desktop.ui.interactive
import moe.boundless.desktop.ui.nav.PushedPage
import moe.boundless.desktop.ui.settings.SliderWithValue
import moe.boundless.desktop.ui.settings.scrollEdgeFade
import moe.boundless.kmp.ui.panel.SettingsGroup
import moe.boundless.kmp.ui.panel.SettingsRow
import moe.boundless.kmp.ui.panel.panelSliderColors
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.panel
import java.text.DateFormat
import java.util.Date
import kotlin.math.round

/**
 * A pushed page of the data screens (downloads, backup, storage and the rest): the back button and title of every pushed page, then
 * either a spinner while the holder reads, or a column that scrolls with a thin bar. [wide] lets the column use the whole width, for a
 * page that lays itself out in two panes; otherwise it holds to the readable width and sits in the middle of the room, so a wide window
 * is not a row of label and arrow a metre long.
 */
@Composable
internal fun DataPage(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: @Composable () -> Unit = {},
    loaded: Boolean = true,
    wide: Boolean = false,
    scrolls: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    PushedPage(title, modifier, subtitle, actions) {
        when {
            !loaded -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { AppSpinner() }
            }

            // A page with lists of its own holds still and lets them scroll.
            !scrolls -> {
                Column(
                    Modifier.fillMaxSize().padding(bottom = Dimens.spaceM),
                    verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap),
                    content = content,
                )
            }

            else -> {
                ScrollColumn(Modifier.fillMaxSize(), wide, content)
            }
        }
    }
}

/** A column that scrolls with the wheel and with a thin bar. It holds to the readable width, in the middle of the room, unless [wide]. */
@Composable
internal fun ScrollColumn(
    modifier: Modifier = Modifier,
    wide: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .then(if (wide) Modifier else Modifier.widthIn(max = Dimens.readableMaxWidth))
                .fillMaxSize()
                .scrollEdgeFade(scroll)
                .verticalScroll(scroll)
                .padding(end = SCROLLBAR_ROOM, bottom = Dimens.spaceXl),
            verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap),
            content = content,
        )
        ColumnScrollbar(scroll, Modifier.align(Alignment.CenterEnd))
    }
}

private val SCROLLBAR_ROOM = 10.dp

/** One titled group of rows: the caps label over a glass group, and an optional note under it. */
@Composable
internal fun DataSection(
    title: String?,
    modifier: Modifier = Modifier,
    note: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        if (title != null) Eyebrow(title)
        SettingsGroup(content = content)
        if (note != null) DataNote(note)
    }
}

/** A short explanation under a group, in the quiet type. */
@Composable
internal fun DataNote(
    text: String,
    modifier: Modifier = Modifier,
) {
    val panel = MaterialTheme.panel
    Text(
        text,
        modifier.fillMaxWidth().padding(top = Dimens.spaceS, start = Dimens.spaceXs, end = Dimens.spaceXs),
        style = panel.typography.style(TextRole.RowSubtitle).copy(color = panel.textMuted),
    )
}

/** The quiet second line type of the look, for text set by hand under a label. */
@Composable
internal fun mutedStyle(): androidx.compose.ui.text.TextStyle {
    val panel = MaterialTheme.panel
    return remember(panel) { panel.typography.style(TextRole.RowSubtitle).copy(color = panel.textMuted) }
}

/**
 * A row with a slider. The value is held while it is dragged and sent once, when the pointer lets go, so a drag does not write the
 * preferences on every pixel. The value snaps to [step] and stays inside [min] and [max].
 */
@Composable
internal fun StepSliderRow(
    title: String,
    note: String,
    value: Int,
    min: Int,
    max: Int,
    step: Int,
    format: (Int) -> String,
    onCommit: (Int) -> Unit,
    modifier: Modifier = Modifier,
    isLast: Boolean = false,
) {
    var drag by remember(value) { mutableFloatStateOf(value.toFloat()) }
    val shown = (round(drag / step) * step).toInt().coerceIn(min, max)
    val commit by rememberUpdatedState(onCommit)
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
                        onValueChange = { drag = it },
                        modifier =
                            Modifier.weight(1f).semantics {
                                contentDescription = title
                                stateDescription = valueText
                            },
                        valueRange = min.toFloat()..max.toFloat(),
                        steps = ((max - min) / step - 1).coerceAtLeast(0),
                        onValueChangeFinished = { commit(shown) },
                        colors = panelSliderColors(),
                    )
                },
            )
        },
        isLast = isLast,
        role = null,
    )
}

/** A small round icon button for the end of a row: the hand cursor, a hover wash, a tip, and a name for the screen reader. */
@Composable
internal fun RowIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val panel = MaterialTheme.panel
    Tip(description) {
        Box(
            modifier
                .size(ROW_BUTTON)
                .interactive(onClick, CircleShape, enabled = enabled)
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(ROW_ICON), tint = if (enabled) panel.textMuted else panel.textMuted.copy(alpha = DISABLED_ICON))
        }
    }
}

private val ROW_BUTTON = 34.dp
private val ROW_ICON = 19.dp
private const val DISABLED_ICON = 0.4f

/** A small pill with a dot of [tone] and a word, for the state of a row. */
@Composable
internal fun TonePill(
    label: String,
    tone: Color,
    modifier: Modifier = Modifier,
) {
    val panel = MaterialTheme.panel
    Row(
        modifier
            .background(tone.copy(alpha = PILL_FILL), panel.shapes.pill)
            .border(1.dp, tone.copy(alpha = PILL_RIM), panel.shapes.pill)
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).background(tone, CircleShape))
        FitLabel(label, style = panel.typography.style(TextRole.Badge).copy(color = panel.text))
    }
}

private const val PILL_FILL = 0.16f
private const val PILL_RIM = 0.55f

/** Shows the message a holder put in its state once, then tells the holder it was shown. */
@Composable
internal fun MessageEffect(
    message: UserMessage?,
    onShown: (Long) -> Unit,
) {
    val notices = LocalNotices.current
    val shown by rememberUpdatedState(onShown)
    LaunchedEffect(message?.id) {
        val current = message ?: return@LaunchedEffect
        notices(current.text)
        shown(current.id)
    }
}

/** A gap that stays out of the way of the last row of a page. */
@Composable
internal fun PageEnd() {
    Spacer(Modifier.height(Dimens.spaceL))
}

/** Sizes and counts as the page words them. */
internal object DataText {
    private const val KIB = 1000L
    private const val UNITS = 3

    /** A size in decimal units, as the shared pages and the Reading Cache limits word it: bytes, then KB, MB and GB. */
    fun bytes(count: Long): String {
        if (count < KIB) return "$count B"
        var value = count.toDouble()
        var unit = -1
        while (value >= KIB && unit < UNITS - 1) {
            value /= KIB
            unit++
        }
        val name = arrayOf("KB", "MB", "GB")[unit.coerceAtLeast(0)]
        val rounded = if (value < TEN) round(value * TEN) / TEN else round(value)
        val text = if (rounded == round(rounded)) rounded.toLong().toString() else rounded.toString()
        return "$text $name"
    }

    /** "1 chapter" or "3 chapters": [count] with [one] or [many]. */
    fun count(
        count: Int,
        one: String,
        many: String = one + "s",
    ): String = "$count ${if (count == 1) one else many}"

    /** How long ago [then] was, as "5 minutes ago", up to a week; after that the date. [now] is passed by a test. */
    fun relative(
        then: Long,
        now: Long = System.currentTimeMillis(),
    ): String {
        val minutes = ((now - then) / MILLIS_PER_MINUTE).coerceAtLeast(0)
        return when {
            minutes < 1 -> "just now"
            minutes < MINUTES_PER_HOUR -> ago(minutes, "minute")
            minutes < MINUTES_PER_DAY -> ago(minutes / MINUTES_PER_HOUR, "hour")
            minutes < MINUTES_PER_WEEK -> ago(minutes / MINUTES_PER_DAY, "day")
            else -> dateTime(then)
        }
    }

    private fun ago(
        count: Long,
        unit: String,
    ): String = if (count == 1L) "1 $unit ago" else "$count ${unit}s ago"

    private const val MILLIS_PER_MINUTE = 60_000L
    private const val MINUTES_PER_HOUR = 60L
    private const val MINUTES_PER_DAY = 24 * MINUTES_PER_HOUR
    private const val MINUTES_PER_WEEK = 7 * MINUTES_PER_DAY

    /** [epochMillis] as a date and a time of day in the reader's own format. */
    fun dateTime(epochMillis: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(epochMillis))

    private const val TEN = 10.0
}
