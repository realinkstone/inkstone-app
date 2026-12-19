package moe.boundless.ui.app.settings.pages

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.reader.replace.TextReplaceEngine
import moe.boundless.core.model.reader.replace.TextReplaceRule
import moe.boundless.feature.settings.textreplace.ReplaceSource
import moe.boundless.feature.settings.textreplace.TextReplaceEvent
import moe.boundless.feature.settings.textreplace.TextReplaceUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.settings_cancel
import moe.boundless.ui.app.resources.settings_delete
import moe.boundless.ui.app.resources.settings_done
import moe.boundless.ui.app.resources.settings_save
import moe.boundless.ui.app.resources.textreplace_actions
import moe.boundless.ui.app.resources.textreplace_add
import moe.boundless.ui.app.resources.textreplace_applies_both
import moe.boundless.ui.app.resources.textreplace_applies_text
import moe.boundless.ui.app.resources.textreplace_applies_titles
import moe.boundless.ui.app.resources.textreplace_apply_text
import moe.boundless.ui.app.resources.textreplace_apply_titles
import moe.boundless.ui.app.resources.textreplace_apply_titles_note
import moe.boundless.ui.app.resources.textreplace_chosen_sources
import moe.boundless.ui.app.resources.textreplace_default_group
import moe.boundless.ui.app.resources.textreplace_delete_all
import moe.boundless.ui.app.resources.textreplace_delete_all_message
import moe.boundless.ui.app.resources.textreplace_delete_all_title
import moe.boundless.ui.app.resources.textreplace_delete_rule
import moe.boundless.ui.app.resources.textreplace_delete_rule_message
import moe.boundless.ui.app.resources.textreplace_delete_rule_title
import moe.boundless.ui.app.resources.textreplace_disable_all
import moe.boundless.ui.app.resources.textreplace_edit_rule
import moe.boundless.ui.app.resources.textreplace_empty_body
import moe.boundless.ui.app.resources.textreplace_empty_title
import moe.boundless.ui.app.resources.textreplace_enable_all
import moe.boundless.ui.app.resources.textreplace_enabled
import moe.boundless.ui.app.resources.textreplace_every_source
import moe.boundless.ui.app.resources.textreplace_except_sources
import moe.boundless.ui.app.resources.textreplace_excluded_sources
import moe.boundless.ui.app.resources.textreplace_export
import moe.boundless.ui.app.resources.textreplace_failing
import moe.boundless.ui.app.resources.textreplace_find
import moe.boundless.ui.app.resources.textreplace_group
import moe.boundless.ui.app.resources.textreplace_group_hint
import moe.boundless.ui.app.resources.textreplace_import
import moe.boundless.ui.app.resources.textreplace_intro
import moe.boundless.ui.app.resources.textreplace_name
import moe.boundless.ui.app.resources.textreplace_name_hint
import moe.boundless.ui.app.resources.textreplace_new_rule
import moe.boundless.ui.app.resources.textreplace_none
import moe.boundless.ui.app.resources.textreplace_only_sources
import moe.boundless.ui.app.resources.textreplace_plain
import moe.boundless.ui.app.resources.textreplace_position
import moe.boundless.ui.app.resources.textreplace_problem_scope
import moe.boundless.ui.app.resources.textreplace_problem_slow
import moe.boundless.ui.app.resources.textreplace_regex
import moe.boundless.ui.app.resources.textreplace_regex_note
import moe.boundless.ui.app.resources.textreplace_removes
import moe.boundless.ui.app.resources.textreplace_replace_hint
import moe.boundless.ui.app.resources.textreplace_replace_with
import moe.boundless.ui.app.resources.textreplace_replaces
import moe.boundless.ui.app.resources.textreplace_run_earlier
import moe.boundless.ui.app.resources.textreplace_run_later
import moe.boundless.ui.app.resources.textreplace_sample
import moe.boundless.ui.app.resources.textreplace_sample_label
import moe.boundless.ui.app.resources.textreplace_source_count
import moe.boundless.ui.app.resources.textreplace_title
import moe.boundless.ui.app.resources.textreplace_try_it
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintCheckRow
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintSwitch
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import org.jetbrains.compose.resources.stringResource

/**
 * The Text replacement page in Mint: the rules in the order they run, filed by group, each with a switch; a rule opens its editor.
 * [onShare] hands the exported rules file to the platform, [onImport] asks the platform for a rules file.
 */
@Composable
public fun TextReplaceScreen(
    state: TextReplaceUiState,
    onEvent: (TextReplaceEvent) -> Unit,
    onShare: (fileName: String, text: String) -> Unit,
    onImport: () -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var editing by remember { mutableStateOf<String?>(null) }
    var confirmingDeleteAll by remember { mutableStateOf(false) }
    val file = state.file
    LaunchedEffect(file?.id) {
        if (file != null) {
            onShare(file.fileName, file.text)
            onEvent(TextReplaceEvent.ExportHandled(file.id, true))
        }
    }
    Box(modifier.fillMaxSize().testTag("textreplace_list")) {
        MintSettingsPage(stringResource(Res.string.textreplace_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                return@MintSettingsPage
            }
            MintBody(stringResource(Res.string.textreplace_intro), color = MintColors.Dim)
            MintSection(stringResource(Res.string.textreplace_actions))
            MintActionRow(
                stringResource(Res.string.textreplace_add),
                { editing = "" },
                Modifier.testTag("textreplace_add"),
                trailing = "+",
            )
            if (state.total > 0) {
                MintActionRow(stringResource(Res.string.textreplace_enable_all), { onEvent(TextReplaceEvent.EnableAll) })
                MintActionRow(stringResource(Res.string.textreplace_disable_all), { onEvent(TextReplaceEvent.DisableAll) })
                MintActionRow(stringResource(Res.string.textreplace_export), { onEvent(TextReplaceEvent.Export) })
            }
            MintActionRow(stringResource(Res.string.textreplace_import), onImport)
            if (state.total > 0) {
                MintTextAction(
                    stringResource(Res.string.textreplace_delete_all),
                    { confirmingDeleteAll = true },
                    tone = MintTone.Error,
                )
            }
            if (state.total == 0) {
                MintSection(stringResource(Res.string.textreplace_empty_title))
                MintBody(stringResource(Res.string.textreplace_empty_body), color = MintColors.Dim)
            } else {
                val defaultGroup = stringResource(Res.string.textreplace_default_group)
                for (group in state.groups) {
                    MintSection(group.name.ifEmpty { defaultGroup })
                    for (rule in group.rules) {
                        MintLineRow(
                            rule.title,
                            Modifier
                                .clickable(role = Role.Button) { editing = rule.id }
                                .testTag("textreplace_rule_${rule.id}"),
                            note = summary(rule),
                        ) {
                            Box(
                                Modifier
                                    .heightIn(min = 44.dp)
                                    .widthIn(min = 52.dp)
                                    .clickable(role = Role.Switch) { onEvent(TextReplaceEvent.SetEnabled(rule.id, !rule.active)) }
                                    .testTag("textreplace_switch_${rule.id}"),
                                contentAlignment = Alignment.Center,
                            ) { MintSwitch(rule.active) }
                        }
                    }
                }
            }
        }
        MintToast(
            state.message?.id,
            state.message?.text,
            { state.message?.let { onEvent(TextReplaceEvent.MessageShown(it.id)) } },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = state.message?.isError == true,
        )
    }
    val target = editing
    if (target != null) {
        val rule = state.groups.flatMap { it.rules }.firstOrNull { it.id == target }
        RuleEditor(rule, state, onEvent, { editing = null }, animate)
    }
    if (confirmingDeleteAll) {
        MintDialog(
            stringResource(Res.string.textreplace_delete_all_title),
            { confirmingDeleteAll = false },
            message = stringResource(Res.string.textreplace_delete_all_message),
            animate = animate,
        ) {
            MintTextAction(stringResource(Res.string.settings_cancel), { confirmingDeleteAll = false })
            MintTextAction(
                stringResource(Res.string.textreplace_delete_all),
                {
                    onEvent(TextReplaceEvent.DeleteAll)
                    confirmingDeleteAll = false
                },
                tone = MintTone.Error,
            )
        }
    }
}

/** What a rule does and where, in two short lines: the change, then how and to what it applies. */
@Composable
private fun summary(rule: TextReplaceRule): String {
    val change =
        if (rule.replacement.isEmpty()) {
            stringResource(Res.string.textreplace_removes, rule.pattern)
        } else {
            stringResource(Res.string.textreplace_replaces, rule.pattern, rule.replacement)
        }
    val applies =
        when {
            rule.applyToContent && rule.applyToTitle -> stringResource(Res.string.textreplace_applies_both)
            rule.applyToContent -> stringResource(Res.string.textreplace_applies_text)
            rule.applyToTitle -> stringResource(Res.string.textreplace_applies_titles)
            else -> ""
        }
    val notes = mutableListOf<String>()
    if (rule.failing) {
        notes += stringResource(Res.string.textreplace_failing)
    } else if (applies.isNotEmpty()) {
        notes += applies
    }
    if (!rule.isRegex) notes += stringResource(Res.string.textreplace_plain)
    if (rule.includeSources.isNotEmpty()) notes += stringResource(Res.string.textreplace_chosen_sources)
    if (rule.excludeSources.isNotEmpty()) notes += stringResource(Res.string.textreplace_excluded_sources)
    return if (notes.isEmpty()) change else change + "\n" + notes.joinToString(", ")
}

@Composable
private fun RuleEditor(
    rule: TextReplaceRule?,
    state: TextReplaceUiState,
    onEvent: (TextReplaceEvent) -> Unit,
    onClose: () -> Unit,
    animate: Boolean,
) {
    var name by remember { mutableStateOf(rule?.name ?: "") }
    var group by remember { mutableStateOf(rule?.group ?: "") }
    var pattern by remember { mutableStateOf(rule?.pattern ?: "") }
    var replacement by remember { mutableStateOf(rule?.replacement ?: "") }
    var isRegex by remember { mutableStateOf(rule?.isRegex ?: true) }
    var content by remember { mutableStateOf(rule?.applyToContent ?: true) }
    var title by remember { mutableStateOf(rule?.applyToTitle ?: false) }
    var enabled by remember { mutableStateOf(rule?.enabled ?: true) }
    var include by remember { mutableStateOf(rule?.includeSources ?: emptyList()) }
    var exclude by remember { mutableStateOf(rule?.excludeSources ?: emptyList()) }
    val sampleDefault = stringResource(Res.string.textreplace_sample)
    var sample by remember { mutableStateOf(sampleDefault) }
    var picking by remember { mutableStateOf<Boolean?>(null) }
    var confirmingDelete by remember { mutableStateOf(false) }

    val draft =
        TextReplaceRule(
            id = rule?.id ?: "",
            pattern = pattern,
            replacement = replacement,
            name = name.trim(),
            group = group.trim(),
            isRegex = isRegex,
            applyToContent = content,
            applyToTitle = title,
            enabled = enabled,
            order = rule?.order ?: 0,
            includeSources = include,
            excludeSources = exclude,
            failing = false,
            updatedAt = 0,
        )
    val patternProblem = TextReplaceEngine.validate(pattern, isRegex, replacement)
    val problem =
        when {
            patternProblem != null -> if (pattern.isEmpty()) null else patternProblem
            !content && !title -> stringResource(Res.string.textreplace_problem_scope)
            state.preview.timedOut -> stringResource(Res.string.textreplace_problem_slow)
            else -> null
        }
    val canSave = patternProblem == null && (content || title) && !state.preview.timedOut
    LaunchedEffect(pattern, replacement, isRegex, sample) { onEvent(TextReplaceEvent.Preview(draft, sample)) }
    val ordered = state.groups.flatMap { it.rules }
    val position = ordered.indexOfFirst { it.id == rule?.id }

    MintSheet(
        onClose,
        title = stringResource(if (rule == null) Res.string.textreplace_new_rule else Res.string.textreplace_edit_rule),
        animate = animate,
        headerActions = {
            MintTextAction(stringResource(Res.string.settings_cancel), onClose)
            MintTextAction(
                stringResource(Res.string.settings_save),
                {
                    onEvent(TextReplaceEvent.Save(draft))
                    onClose()
                },
                Modifier.testTag("textreplace_save"),
                tone = MintTone.Accent,
                enabled = canSave,
            )
        },
    ) {
        MintTextField(
            name,
            {
                name = it
            },
            Modifier.padding(
                top = 8.dp,
            ),
            label = stringResource(Res.string.textreplace_name),
            placeholder = stringResource(Res.string.textreplace_name_hint),
        )
        MintTextField(
            group,
            {
                group = it
            },
            Modifier.padding(
                top = 8.dp,
            ),
            label = stringResource(Res.string.textreplace_group),
            placeholder = stringResource(Res.string.textreplace_group_hint),
        )
        MintTextField(
            pattern,
            { pattern = it },
            Modifier.padding(top = 8.dp),
            label = stringResource(Res.string.textreplace_find),
            singleLine = false,
            fieldModifier = Modifier.testTag("textreplace_pattern"),
            isError = problem != null && patternProblem != null,
        )
        MintTextField(
            replacement,
            { replacement = it },
            Modifier.padding(top = 8.dp),
            label = stringResource(Res.string.textreplace_replace_with),
            placeholder = stringResource(Res.string.textreplace_replace_hint),
            singleLine = false,
            fieldModifier = Modifier.testTag("textreplace_replacement"),
        )
        if (problem != null) {
            MintBody(problem, Modifier.testTag("textreplace_problem"), color = MintColors.ErrorInk)
        }
        MintToggleRow(stringResource(Res.string.textreplace_regex), isRegex, {
            isRegex = it
        }, note = stringResource(Res.string.textreplace_regex_note))
        MintToggleRow(stringResource(Res.string.textreplace_apply_text), content, { content = it })
        MintToggleRow(stringResource(Res.string.textreplace_apply_titles), title, {
            title = it
        }, note = stringResource(Res.string.textreplace_apply_titles_note))
        MintToggleRow(stringResource(Res.string.textreplace_enabled), enabled, { enabled = it })
        val every = stringResource(Res.string.textreplace_every_source)
        val none = stringResource(Res.string.textreplace_none)
        MintActionRow(
            stringResource(Res.string.textreplace_only_sources),
            { picking = true },
            Modifier.testTag("textreplace_include"),
            note = sourcesValue(include, every, state),
        )
        MintActionRow(
            stringResource(Res.string.textreplace_except_sources),
            { picking = false },
            Modifier.testTag("textreplace_exclude"),
            note = sourcesValue(exclude, none, state),
        )
        MintSection(stringResource(Res.string.textreplace_try_it))
        MintTextField(
            sample,
            { sample = it },
            label = stringResource(Res.string.textreplace_sample_label),
            singleLine = false,
            fieldModifier = Modifier.testTag("textreplace_sample"),
        )
        MintBody(
            if (state.preview.ready) state.preview.text else sample,
            Modifier.padding(top = 8.dp).testTag("textreplace_preview"),
        )
        if (rule != null) {
            if (position > 0) {
                MintActionRow(
                    stringResource(Res.string.textreplace_run_earlier),
                    { onEvent(TextReplaceEvent.Move(rule.id, true)) },
                    note = stringResource(Res.string.textreplace_position, position + 1, ordered.size),
                )
            }
            if (position in 0 until ordered.size - 1) {
                MintActionRow(
                    stringResource(Res.string.textreplace_run_later),
                    { onEvent(TextReplaceEvent.Move(rule.id, false)) },
                    note = stringResource(Res.string.textreplace_position, position + 1, ordered.size),
                )
            }
            MintTextAction(
                stringResource(Res.string.textreplace_delete_rule),
                { confirmingDelete = true },
                Modifier.testTag("textreplace_delete"),
                tone = MintTone.Error,
            )
        }
    }
    val scope = picking
    if (scope != null) {
        SourcePicker(
            stringResource(if (scope) Res.string.textreplace_only_sources else Res.string.textreplace_except_sources),
            state.sources,
            if (scope) include else exclude,
            { chosen ->
                if (scope) include = chosen else exclude = chosen
                picking = null
            },
            { picking = null },
            animate,
        )
    }
    if (confirmingDelete && rule != null) {
        MintDialog(
            stringResource(Res.string.textreplace_delete_rule_title),
            { confirmingDelete = false },
            message = stringResource(Res.string.textreplace_delete_rule_message),
            animate = animate,
        ) {
            MintTextAction(stringResource(Res.string.settings_cancel), { confirmingDelete = false })
            MintTextAction(
                stringResource(Res.string.settings_delete),
                {
                    onEvent(TextReplaceEvent.Delete(rule.id))
                    confirmingDelete = false
                    onClose()
                },
                tone = MintTone.Error,
            )
        }
    }
}

@Composable
private fun sourcesValue(
    ids: List<String>,
    empty: String,
    state: TextReplaceUiState,
): String =
    when {
        ids.isEmpty() -> empty
        ids.size == 1 -> state.sources.firstOrNull { it.id == ids[0] }?.name ?: ids[0]
        else -> stringResource(Res.string.textreplace_source_count, ids.size)
    }

/** Local Files and the installed sources with a tick when chosen. A source the rule names that is gone stays so it can be taken out. */
@Composable
private fun SourcePicker(
    title: String,
    choices: List<ReplaceSource>,
    selected: List<String>,
    onDone: (List<String>) -> Unit,
    onCancel: () -> Unit,
    animate: Boolean,
) {
    var chosen by remember { mutableStateOf(selected) }
    val rows = choices.map { it.id to it.name } + selected.filter { id -> choices.none { it.id == id } }.map { it to it }
    MintSheet(
        onCancel,
        title = title,
        animate = animate,
        headerActions = {
            MintTextAction(stringResource(Res.string.settings_cancel), onCancel)
            MintTextAction(
                stringResource(Res.string.settings_done),
                { onDone(rows.map { it.first }.filter { it in chosen }) },
                Modifier.testTag("textreplace_sources_done"),
                tone = MintTone.Accent,
            )
        },
    ) {
        for ((id, name) in rows) {
            MintCheckRow(
                name,
                id in chosen,
                { on -> chosen = if (on) chosen + id else chosen - id },
                Modifier.testTag("textreplace_source_$id"),
            )
        }
    }
}
