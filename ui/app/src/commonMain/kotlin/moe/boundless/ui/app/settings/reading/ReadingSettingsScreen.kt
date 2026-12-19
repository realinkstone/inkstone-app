package moe.boundless.ui.app.settings.reading

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.reader.NovelPreset
import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.core.model.reader.TapGridArea
import moe.boundless.feature.reader.settings.ReadingSettingsEvent
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.reader.settings.ReadingSettingsSurface
import moe.boundless.feature.reader.settings.ReadingSettingsUiState
import moe.boundless.feature.reader.settings.SettingRow
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.allStringResources
import moe.boundless.ui.app.settings.MintPick
import moe.boundless.ui.app.settings.MintPickRow
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.app.settings.SettingsSliderRow
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintOptionRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.floor
import androidx.compose.ui.draw.alpha as drawAlpha

/** Test tags of the Reading settings page. */
public object ReadingSettingsTags {
    public const val SCREEN: String = "reading_screen"

    public fun kind(kind: ReadingSettingsKind): String = "reading_kind_${kind.name}"

    public fun row(id: String): String = "reading_row_$id"
}

/** The most options a choice lists in the page; more open a sheet. */
private const val INLINE_OPTIONS = 4

@Composable
private fun text(name: String): String? = Res.allStringResources["reading_$name"]?.let { stringResource(it) }

@Composable
private fun label(name: String): String = text(name) ?: name

private fun word(entry: String): String = entry.take(1).lowercase() + entry.drop(1)

private fun roundHalfUp(value: Double): Long = if (!value.isFinite() || abs(value) >= 1e15) 0 else floor(value + 0.5).toLong()

private fun oneDecimal(value: Double): String {
    val tenths = roundHalfUp(value * 10)
    return (if (tenths < 0) "-" else "") + (abs(tenths) / 10) + "." + (abs(tenths) % 10)
}

private val percent =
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
private val points = setOf("pageSpacing", "longStripSidePadding", "paragraphSpacing")

/** What the value of the slider [id] says next to its title, as a format name and the number to put in it. */
private fun valueFormat(
    id: String,
    value: Double,
): Pair<String?, String> {
    val whole = roundHalfUp(value).toString()
    return when {
        id in percent -> "ui_value_percent" to whole
        id in points -> "ui_value_points" to whole
        id == "flashDurationMs" -> "ui_value_milliseconds" to whole
        id == "lineSpacing" -> "ui_value_multiplier" to oneDecimal(value)
        id == "postScrollTapCooldown" -> "ui_value_seconds" to oneDecimal(value)
        id == "autoScrollSpeed" -> "ui_value_pixelsPerSecond" to whole
        id == "flashEveryPages" -> (if (roundHalfUp(value) == 1L) "ui_value_everyPage" else "ui_value_everyPages") to whole
        id == "autoPageTurnSeconds" -> (if (roundHalfUp(value) == 0L) "ui_value_off" else "ui_value_seconds") to whole
        else -> null to whole
    }
}

private fun valueText(
    id: String,
    value: Double,
    templates: Map<String, String?>,
): String {
    val (format, number) = valueFormat(id, value)
    val template = format?.let { templates[it] } ?: return number
    return template.replace("%1\$s", number).replace("%%", "%")
}

private val valueKeys =
    listOf(
        "ui_value_percent",
        "ui_value_points",
        "ui_value_milliseconds",
        "ui_value_multiplier",
        "ui_value_seconds",
        "ui_value_pixelsPerSecond",
        "ui_value_everyPage",
        "ui_value_everyPages",
        "ui_value_off",
    )

/** The step grid held to the range, as the Swift slider rules hold it. */
private fun snap(
    value: Double,
    min: Double,
    max: Double,
    step: Double,
): Double {
    if (step <= 0 || max <= min) return value.coerceIn(min, maxOf(max, min))
    val top = min + floor((max - min) / step + 1e-9) * step
    val held = value.coerceIn(min, top)
    val ticks = roundHalfUp((held - min) / step).toDouble()
    return (min + ticks * step).coerceIn(min, top).let { kotlin.math.round(it * 1_000_000.0) / 1_000_000.0 }
}

/**
 * The Reading settings page in Mint, opened on [initial]: a switch for General, Comics and Novels, each over its own state. Every row
 * is drawn from the holder's data (a switch, slider, choice or button), the tap grid and floating buttons open editors, and a novel
 * adds its ready-made looks and the Text Replacement row.
 */
@Composable
public fun ReadingSettingsScreen(
    general: ReadingSettingsUiState,
    comics: ReadingSettingsUiState,
    novels: ReadingSettingsUiState,
    initial: ReadingSettingsKind,
    onEvent: (ReadingSettingsKind, ReadingSettingsEvent) -> Unit,
    onBack: (() -> Unit)?,
    onManageRules: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var kind by remember { mutableStateOf(initial) }
    val state =
        when (kind) {
            ReadingSettingsKind.General -> general
            ReadingSettingsKind.Comics -> comics
            ReadingSettingsKind.Novels -> novels
        }
    MintSettingsPage(label("ui_title"), onBack, modifier.testTag(ReadingSettingsTags.SCREEN), contentPadding, animate) {
        val kindNames = ReadingSettingsKind.entries.associateWith { label("ui_kind_${word(it.name)}") }
        MintChoices(
            ReadingSettingsKind.entries,
            kind,
            { kindNames.getValue(it) },
            { kind = it },
            Modifier.padding(top = 8.dp, bottom = 4.dp),
            optionModifier = { Modifier.testTag(ReadingSettingsTags.kind(it)) },
        )
        if (!state.isLoaded) {
            Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
            return@MintSettingsPage
        }
        ReadingSettingsRows(state, { onEvent(kind, it) }, onManageRules, animate)
    }
}

/**
 * The rows of one kind's reading settings, section by section, with their editors: the body of the Reading settings page and of the
 * reader's quick settings sheet. [onManageRules] opens the text replacement rules.
 */
@Composable
public fun ReadingSettingsRows(
    state: ReadingSettingsUiState,
    send: (ReadingSettingsEvent) -> Unit,
    onManageRules: () -> Unit,
    animate: Boolean = true,
) {
    var editor by remember { mutableStateOf<String?>(null) }
    if (state.kind == ReadingSettingsKind.Novels && state.sections.isNotEmpty()) PresetStrip(state, send)
    val replaceBefore = if (state.surface is ReadingSettingsSurface.QuickSheet) "reset" else "actions"
    for (section in state.sections) {
        if (section.rows.isEmpty()) continue
        if (state.kind == ReadingSettingsKind.Novels && section.id == replaceBefore) TextReplaceBlock(state, onManageRules)
        MintSection(label("section_${section.id}"))
        for (row in section.rows) RowView(row, state, send, animate, onEdit = { editor = it })
    }
    if (state.kind == ReadingSettingsKind.Novels && state.sections.none { it.id == replaceBefore }) {
        TextReplaceBlock(state, onManageRules)
    }
    val open = editor?.let { id -> state.sections.firstNotNullOfOrNull { s -> s.rows.firstOrNull { it.id == id } } }
    when (open) {
        is SettingRow.TapGrid -> TapGridEditor(open, state.kind, send, animate) { editor = null }
        is SettingRow.FloatingButtons -> FloatingEditor(open, send, animate) { editor = null }
        else -> if (editor != null) editor = null
    }
}

@Composable
private fun TextReplaceBlock(
    state: ReadingSettingsUiState,
    manage: () -> Unit,
) {
    val summary = state.textReplace
    val note =
        if (summary == null || summary.total == 0) {
            label("x_textreplace_empty")
        } else {
            label(if (summary.total == 1) "x_textreplace_one" else "x_textreplace_other")
                .replace("%1\$s", summary.on.toString())
                .replace("%2\$s", summary.total.toString())
        }
    MintSection(label("x_textreplace_title"))
    MintActionRow(label("x_textreplace_title"), manage, Modifier.testTag("reading_text_replace"), note = note)
}

@Composable
private fun PresetStrip(
    state: ReadingSettingsUiState,
    send: (ReadingSettingsEvent) -> Unit,
) {
    val current =
        state.sections
            .flatMap { it.rows }
            .filterIsInstance<SettingRow.Choice>()
            .associate { it.id to it.selected.lowercase() }
    MintSection(text("ui_presets") ?: "Looks")
    for (preset in NovelPreset.entries) {
        val chosen = current["font"] == preset.font.name.lowercase() && current["textBackground"] == preset.page.name.lowercase()
        MintOptionRow(
            label("preset_${word(preset.name)}"),
            chosen,
            { send(ReadingSettingsEvent.ApplyNovelPreset(preset)) },
            Modifier.testTag("reading_preset_${preset.name}"),
        )
    }
}

@Composable
private fun RowView(
    row: SettingRow,
    state: ReadingSettingsUiState,
    send: (ReadingSettingsEvent) -> Unit,
    animate: Boolean,
    onEdit: (String) -> Unit,
) {
    val title = label(row.id)
    val tag = Modifier.testTag(ReadingSettingsTags.row(row.id))
    when (row) {
        is SettingRow.Toggle -> {
            val hint = text(row.hintId?.let { "hint_$it" } ?: "${row.id}_summary")
            Box(Modifier.alpha(row.enabled)) {
                MintToggleRow(title, row.value, { if (row.enabled) send(ReadingSettingsEvent.SetToggle(row.id, it)) }, tag, hint)
            }
        }

        is SettingRow.Slider -> {
            val templates = mutableMapOf<String, String?>()
            for (key in valueKeys) templates[key] = text(key)
            SettingsSliderRow(
                title,
                row.value,
                row.min,
                row.max,
                row.step,
                { valueText(row.id, it, templates) },
                { send(ReadingSettingsEvent.SetNumber(row.id, snap(it, row.min, row.max, row.step))) },
                tag,
                text("${row.id}_summary"),
                row.enabled,
            )
        }

        is SettingRow.Choice -> {
            val names = row.options.map { MintPick(it.id, text("${row.id}_${it.id}") ?: it.id) }
            val note = text("${row.id}_summary")
            if (row.options.size <= INLINE_OPTIONS) {
                Column(tag.alpha(row.enabled)) {
                    MintLineRow(title, note = note)
                    MintChoices(
                        names,
                        names.firstOrNull { it.key == row.selected } ?: names.firstOrNull() ?: MintPick("", ""),
                        { it.label },
                        { if (row.enabled) send(ReadingSettingsEvent.SetChoice(row.id, it.key)) },
                        Modifier.padding(bottom = 8.dp),
                    )
                }
            } else {
                Box(tag.alpha(row.enabled)) {
                    MintPickRow(
                        title,
                        names,
                        row.selected,
                        { if (row.enabled) send(ReadingSettingsEvent.SetChoice(row.id, it)) },
                        note = note,
                        animate = animate,
                    )
                }
            }
        }

        is SettingRow.Action -> {
            ActionRow(row, state, title, send, tag)
        }

        is SettingRow.TapGrid -> {
            MintActionRow(title, { onEdit(row.id) }, tag, row.enabled, note = text("${row.id}_summary"))
        }

        is SettingRow.FloatingButtons -> {
            val floatingNames = ReaderFloatingButton.entries.associateWith { label("floating_${it.name.lowercase()}") }
            val picked = row.picks.joinToString(", ") { floatingNames.getValue(it) }
            MintActionRow(title, { onEdit(row.id) }, tag, row.enabled, note = picked.ifEmpty { text("${row.id}_summary") })
        }
    }
}

private fun Modifier.alpha(enabled: Boolean): Modifier = if (enabled) this else drawAlpha(0.45f)

@Composable
private fun ActionRow(
    row: SettingRow.Action,
    state: ReadingSettingsUiState,
    title: String,
    send: (ReadingSettingsEvent) -> Unit,
    tag: Modifier,
) {
    var asking by remember { mutableStateOf(false) }
    val count = state.titleFilterCount
    val note =
        if (row.id == "clearTitleFilters" && count > 0) {
            label(if (count == 1) "clearTitleFilters_count_one" else "clearTitleFilters_count_other").replace("%lld", count.toString())
        } else {
            text("${row.id}_summary")
        }
    val run = { send(ReadingSettingsEvent.Run(row.id)) }
    if (row.destructive) {
        Column(tag) {
            MintActionRow(title, { asking = true }, enabled = row.enabled, note = note)
        }
    } else {
        MintActionRow(title, run, tag, row.enabled, note = note)
    }
    if (asking) {
        MintDialog(label("${row.id}_confirm_title"), { asking = false }, message = text("${row.id}_confirm_message")) {
            MintTextAction(label("ui_cancel"), { asking = false })
            MintTextAction(
                label("${row.id}_confirm_action"),
                {
                    asking = false
                    run()
                },
                tone = MintTone.Error,
            )
        }
    }
}

@Composable
private fun actionName(
    action: TapGridAction,
    kind: ReadingSettingsKind,
): String {
    var name = word(action.name)
    if (name == "showMenu") name += if (kind == ReadingSettingsKind.Comics) "_comics" else "_novels"
    return text("ui_action_$name") ?: action.name
}

@Composable
private fun TapGridEditor(
    row: SettingRow.TapGrid,
    kind: ReadingSettingsKind,
    send: (ReadingSettingsEvent) -> Unit,
    animate: Boolean,
    onClose: () -> Unit,
) {
    val comic = kind == ReadingSettingsKind.Comics
    var cell by remember { mutableStateOf<TapGridArea?>(null) }
    var asking by remember { mutableStateOf<String?>(null) }
    val caption =
        when {
            comic && row.custom -> "ui_grid_caption_onComics"
            comic -> "ui_grid_caption_offComics"
            row.custom -> "ui_grid_caption_onNovels"
            else -> "ui_grid_caption_offNovels"
        }
    MintSheet(onClose, title = label("ui_grid_title"), doneLabel = label("ui_close"), animate = animate) {
        val fonts = LocalMintFonts.current
        for (band in 0 until 3) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (column in 0 until 3) {
                    val area = TapGridArea.entries[band * 3 + column]
                    val value = row.grid?.cell(area)
                    Column(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 84.dp)
                            .border(BorderStroke(1.dp, MintColors.Line))
                            .clickable { cell = area }
                            .padding(6.dp)
                            .testTag("reading_grid_${area.name}"),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        BasicText(
                            actionName(value?.tap ?: TapGridAction.None, kind),
                            style = MintType.title(fonts).copy(color = MintColors.Bone, textAlign = TextAlign.Center),
                        )
                        if (comic) {
                            BasicText(
                                label("ui_grid_hold").replace("%1\$s", actionName(value?.longTap ?: TapGridAction.None, kind)),
                                style = MintType.label(fonts).copy(textAlign = TextAlign.Center),
                            )
                        }
                    }
                }
            }
        }
        MintBody(label(caption), color = MintColors.Dim)
        MintTextAction(label("ui_grid_reset"), { asking = "reset" }, Modifier.testTag("reading_grid_reset"))
        MintTextAction(label("ui_grid_clear"), { send(ReadingSettingsEvent.ClearTapGrid) }, Modifier.testTag("reading_grid_clear"))
        if (kind == ReadingSettingsKind.Novels && row.custom) {
            MintTextAction(label("ui_grid_presets"), { asking = "presets" }, Modifier.testTag("reading_grid_presets"))
        }
    }
    val area = cell
    if (area != null) {
        val value = row.grid?.cell(area)
        val tap = value?.tap ?: TapGridAction.None
        val long = value?.longTap ?: TapGridAction.None
        MintSheet({ cell = null }, title = label("ui_area_${word(area.name)}"), doneLabel = label("ui_close"), animate = animate) {
            MintSection(label("ui_grid_group_tap"))
            for (action in TapGridAction.entries) {
                MintOptionRow(actionName(action, kind), action == tap, {
                    send(ReadingSettingsEvent.SetTapGridCell(area, action, if (comic) long else TapGridAction.None))
                })
            }
            if (comic) {
                MintSection(label("ui_grid_group_longTap"))
                for (action in TapGridAction.entries) {
                    MintOptionRow(actionName(action, kind), action == long, {
                        send(ReadingSettingsEvent.SetTapGridCell(area, tap, action))
                    })
                }
            }
        }
    }
    val ask = asking
    if (ask != null) {
        val reset = ask == "reset"
        val message =
            if (reset) {
                label(
                    if (comic) "ui_grid_reset_message_comics" else "ui_grid_reset_message_novels",
                )
            } else {
                label("ui_grid_presets_message")
            }
        MintDialog(
            label(if (reset) "ui_grid_reset_title" else "ui_grid_presets_title"),
            { asking = null },
            message = message,
        ) {
            MintTextAction(label("ui_cancel"), { asking = null })
            MintTextAction(
                label(if (reset) "ui_grid_reset_action" else "ui_grid_presets_action"),
                {
                    asking = null
                    send(if (reset) ReadingSettingsEvent.ResetTapGrid else ReadingSettingsEvent.UseTapPreset)
                },
                tone = MintTone.Error,
            )
        }
    }
}

@Composable
private fun FloatingEditor(
    row: SettingRow.FloatingButtons,
    send: (ReadingSettingsEvent) -> Unit,
    animate: Boolean,
    onClose: () -> Unit,
) {
    MintSheet(onClose, title = label(row.id), doneLabel = label("ui_close"), animate = animate) {
        for (button in ReaderFloatingButton.entries) {
            val index = row.picks.indexOf(button)
            val picked = index >= 0
            val enabled = picked || row.picks.size < row.max
            Box(Modifier.alpha(enabled)) {
                MintOptionRow(
                    label("floating_${button.name.lowercase()}"),
                    picked,
                    { if (enabled) send(ReadingSettingsEvent.ToggleFloatingButton(button)) },
                    Modifier.testTag("reading_floating_${button.name}"),
                    trailing = if (picked) (index + 1).toString() else null,
                )
            }
        }
        if (row.picks.size >= row.max) MintBody(label("ui_floating_full"), color = MintColors.Dim)
    }
}
