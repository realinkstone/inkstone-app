package app.inkstone.ios.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkButton
import app.inkstone.ui.ink.InkButtonKind
import app.inkstone.ui.ink.InkPillTabs
import app.inkstone.ui.ink.InkRow
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkSwitch
import app.inkstone.ui.ink.InkText
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.settings.ReadingSettingsEvent
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.reader.settings.ReadingSettingsSurface
import moe.boundless.feature.reader.settings.ReadingSettingsUiState
import moe.boundless.feature.reader.settings.ReadingSettingsViewModel
import moe.boundless.feature.reader.settings.SettingRow
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The reader's quick settings, as on Android: the rows of a settings holder made for this title's quick sheet, so the reading mode and
 * the colour filter apply to the title, and All reading settings for the full page.
 */
@Composable
internal fun QuickSettingsSheet(
    state: ReaderUiState,
    insets: PaddingValues,
    send: (ReaderEvent) -> Unit,
) {
    val series = state.title?.series ?: return
    val kind = if (state.kind == ReaderKind.Novel) ReadingSettingsKind.Novels else ReadingSettingsKind.Comics
    val surface = remember(series) { ReadingSettingsSurface.QuickSheet(series) }
    val vm =
        koinViewModel<ReadingSettingsViewModel>(
            key = "reader_quick_${series.sourceId}_${series.mangaId}_${kind.name}",
            parameters = { parametersOf(kind, surface) },
        )
    val settings by vm.state.collectAsState()
    LaunchedEffect(settings.message) { settings.message?.let { vm.onEvent(ReadingSettingsEvent.MessageShown(it.id)) } }
    var asking by remember { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize()) {
        SheetFrame(
            if (kind ==
                ReadingSettingsKind.Novels
            ) {
                "Novel settings"
            } else {
                "Comic settings"
            },
            insets,
            { send(ReaderEvent.CloseSheet) },
        ) {
            if (!settings.isLoaded) return@SheetFrame
            SettingsRows(settings, vm::onEvent, { send(ReaderEvent.OpenTextReplace) }) { asking = it }
            Box(Modifier.fillMaxWidth().padding(InkSpace.Gutter), Alignment.Center) {
                InkButton("All reading settings", { send(ReaderEvent.OpenReadingSettings) }, Modifier.fillMaxWidth())
            }
        }
        asking?.let { id -> ConfirmAction(id, insets, { asking = null }) { vm.onEvent(ReadingSettingsEvent.Run(id)) } }
    }
}

// A row that changes more than itself asks first, in the words the settings page uses.
@Composable
private fun ConfirmAction(
    id: String,
    insets: PaddingValues,
    onDone: () -> Unit,
    onRun: () -> Unit,
) {
    ReaderDialog(insets, onDone) {
        BasicText(QUICK_LABELS["${id}_confirm_title"] ?: quickLabel(id), style = InkText.heading(24))
        QUICK_LABELS["${id}_confirm_message"]?.let { BasicText(it, style = InkText.body()) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InkButton("Cancel", onDone, Modifier.weight(1f), kind = InkButtonKind.Ghost)
            InkButton(QUICK_LABELS["${id}_confirm_action"] ?: "OK", {
                onRun()
                onDone()
            }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SettingsRows(
    state: ReadingSettingsUiState,
    send: (ReadingSettingsEvent) -> Unit,
    onManageRules: () -> Unit,
    ask: (String) -> Unit,
) {
    for (section in state.sections) {
        if (section.rows.isEmpty()) continue
        SettingTitle(quickLabel("section_${section.id}"))
        for (row in section.rows) SettingRowView(row, state, send, ask)
    }
    val replace = state.textReplace
    if (state.kind == ReadingSettingsKind.Novels && replace != null) {
        SettingTitle("Text Replacement")
        InkRow(
            "Text Replacement",
            subtitle = if (replace.total == 0) "No rules yet" else "${replace.on} of ${replace.total} rules on",
            onClick = onManageRules,
        )
    }
}

@Composable
private fun SettingRowView(
    row: SettingRow,
    state: ReadingSettingsUiState,
    send: (ReadingSettingsEvent) -> Unit,
    ask: (String) -> Unit,
) {
    val title = quickLabel(row.id)
    val summary = QUICK_LABELS["${row.id}_summary"]
    val faded = Modifier.alpha(if (row.enabled) 1f else DISABLED_ALPHA)
    when (row) {
        is SettingRow.Toggle -> {
            InkRow(
                title,
                faded,
                subtitle = summary,
                onClick = if (row.enabled) ({ send(ReadingSettingsEvent.SetToggle(row.id, !row.value)) }) else null,
                trailing = { InkSwitch(row.value, { if (row.enabled) send(ReadingSettingsEvent.SetToggle(row.id, it)) }) },
            )
        }

        is SettingRow.Slider -> {
            SliderRow(title, summary, row, faded) { send(ReadingSettingsEvent.SetNumber(row.id, it)) }
        }

        is SettingRow.Choice -> {
            Column(faded.fillMaxWidth().padding(vertical = 10.dp)) {
                Column(Modifier.padding(horizontal = InkSpace.Gutter)) {
                    BasicText(title, style = InkText.title())
                    summary?.let { BasicText(it, style = InkText.small()) }
                }
                Spacer(Modifier.height(8.dp))
                val words = row.options.map { QUICK_LABELS["${row.id}_${it.id}"] ?: humanize(it.id) }
                InkPillTabs(words, row.options.indexOfFirst { it.id == row.selected }.coerceAtLeast(0), {
                    if (row.enabled) send(ReadingSettingsEvent.SetChoice(row.id, row.options[it].id))
                })
            }
        }

        is SettingRow.Action -> {
            val count = state.titleFilterCount
            val note = summary ?: if (count > 0) "$count titles" else null
            InkRow(
                title,
                faded,
                subtitle = note,
                onClick =
                    if (!row.enabled) {
                        null
                    } else if (QUICK_LABELS.containsKey("${row.id}_confirm_title")) {
                        { ask(row.id) }
                    } else {
                        { send(ReadingSettingsEvent.Run(row.id)) }
                    },
            )
        }

        // The tap grid and the floating buttons have their editors on the full settings page.
        is SettingRow.TapGrid, is SettingRow.FloatingButtons -> {}
    }
}

@Composable
private fun SliderRow(
    title: String,
    summary: String?,
    row: SettingRow.Slider,
    modifier: Modifier,
    onChange: (Double) -> Unit,
) {
    val c = Ink.colors
    var dragging by remember { mutableStateOf<Double?>(null) }
    val shown = dragging ?: row.value

    fun snap(v: Double): Double {
        val held = v.coerceIn(row.min, row.max)
        return if (row.step > 0) (row.min + ((held - row.min) / row.step).roundToInt() * row.step).coerceIn(row.min, row.max) else held
    }
    Column(modifier.fillMaxWidth().padding(horizontal = InkSpace.Gutter, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText(title, style = InkText.title())
                summary?.let { BasicText(it, style = InkText.small()) }
            }
            BasicText(valueText(row.id, shown, row.step), style = InkText.figure(18).copy(color = c.seal))
        }
        Spacer(Modifier.height(10.dp))
        val density = LocalDensity.current
        BoxWithConstraints(Modifier.fillMaxWidth().height(28.dp), contentAlignment = Alignment.CenterStart) {
            val width = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            val span = (row.max - row.min).takeIf { it > 0 } ?: 1.0

            fun at(x: Float): Double = snap(row.min + (x / width).coerceIn(0f, 1f) * span)
            val f = ((shown - row.min) / span).toFloat().coerceIn(0f, 1f)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(c.hairline),
            )
            Box(
                Modifier
                    .fillMaxWidth(f)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(c.seal),
            )
            Box(
                Modifier
                    .offset(x = with(density) { (width * f).toDp() } - 9.dp)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(c.seal)
                    .border(2.dp, c.paper, CircleShape),
            )
            if (row.enabled) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(width, row.min, row.max, row.step) { detectTapGestures { onChange(at(it.x)) } }
                        .pointerInput(width, row.min, row.max, row.step) {
                            detectHorizontalDragGestures(
                                onDragStart = { dragging = at(it.x) },
                                onDragEnd = {
                                    dragging?.let(onChange)
                                    dragging = null
                                },
                                onDragCancel = { dragging = null },
                            ) { change, _ -> dragging = at(change.position.x) }
                        },
                )
            }
        }
    }
}

private val PERCENT_ROWS =
    setOf(
        "brightness",
        "contrast",
        "saturation",
        "dimmerOpacity",
        "cropAmount",
        "volumeKeyScrollPercent",
        "fontSize",
        "margins",
        "marginsVertical",
    )

private fun valueText(
    id: String,
    value: Double,
    step: Double,
): String {
    val number =
        if (step >= 1.0 || abs(value - value.roundToInt()) < EPSILON) {
            value.roundToInt().toString()
        } else {
            val tenths = (value * TENTHS).roundToInt()
            "${tenths / TENTHS.toInt()}.${abs(tenths % TENTHS.toInt())}"
        }
    return if (id in PERCENT_ROWS) "$number%" else number
}

/** The words for a settings row id, or the id spelled out when there are none. */
internal fun quickLabel(id: String): String = QUICK_LABELS[id] ?: humanize(id.removePrefix("section_"))

private fun humanize(id: String): String =
    id
        .replace(Regex("([a-z])([A-Z])"), "$1 $2")
        .replace('_', ' ')
        .replaceFirstChar { it.uppercase() }

private const val DISABLED_ALPHA = 0.45f
private const val EPSILON = 1e-9
private const val TENTHS = 10.0
