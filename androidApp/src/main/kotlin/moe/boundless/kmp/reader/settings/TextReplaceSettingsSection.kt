package moe.boundless.kmp.reader.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.SubdirectoryArrowRight
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReplaceUi
import moe.boundless.feature.reader.settings.TextReplaceSummary
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.panel.SectionEyebrow
import moe.boundless.kmp.ui.panel.SettingsGroup
import moe.boundless.kmp.ui.panel.SettingsRow
import moe.boundless.kmp.ui.panel.SettingsSwitchRow
import moe.boundless.kmp.ui.tag

/**
 * What the text replacement rules add to the settings of a novel. On the Reading settings page that is one row, Text Replacement,
 * which opens the page of rules; in the reader's quick sheet it is the rules for this title: a switch for the whole title, a switch
 * per rule that applies to its source, and Manage Rules. [onManage] opens the Text Replacement page from either place.
 */
internal class ReplaceExtras(
    val onManage: () -> Unit,
    /** The rules of the open title, on the reader's quick sheet only. */
    val sheet: ReplaceUi? = null,
    /** Where the sheet's switches go. */
    val onReader: (ReaderEvent) -> Unit = {},
)

@Composable
internal fun TextReplaceSettingsSection(
    extras: ReplaceExtras,
    summary: TextReplaceSummary?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        SectionEyebrow(label = stringResource(R.string.textreplace_title))
        val sheet = extras.sheet
        if (sheet == null) {
            PageRow(summary = summary, onClick = extras.onManage)
        } else {
            SheetBlock(replace = sheet, onReader = extras.onReader, onManage = extras.onManage)
        }
    }
}

@Composable
private fun PageRow(
    summary: TextReplaceSummary?,
    onClick: () -> Unit,
) {
    SettingsGroup {
        SettingsRow(
            label = stringResource(R.string.textreplace_title),
            subtitle =
                if (summary == null || summary.total == 0) {
                    stringResource(R.string.textreplace_row_empty)
                } else {
                    pluralStringResource(R.plurals.textreplace_row_summary, summary.total, summary.on, summary.total)
                },
            icon = Icons.Outlined.FindReplace,
            onClick = onClick,
            isLast = true,
            modifier = Modifier.tag(TextReplaceSettingsTags.ROW),
        )
    }
}

@Composable
private fun SheetBlock(
    replace: ReplaceUi,
    onReader: (ReaderEvent) -> Unit,
    onManage: () -> Unit,
) {
    SettingsGroup {
        SettingsSwitchRow(
            label = stringResource(R.string.textreplace_sheet_apply),
            checked = !replace.allOff,
            onCheckedChange = { onReader(ReaderEvent.SetReplaceAll(it)) },
            icon = Icons.Outlined.FindReplace,
            subtitle =
                stringResource(if (replace.rules.isEmpty()) R.string.textreplace_sheet_none else R.string.textreplace_sheet_apply_summary),
            modifier = Modifier.tag(TextReplaceSettingsTags.APPLY),
        )
        if (!replace.allOff) {
            for (rule in replace.rules) {
                key(rule.id) {
                    SettingsSwitchRow(
                        label = rule.title,
                        checked = rule.on,
                        onCheckedChange = { onReader(ReaderEvent.SetReplaceRule(rule.id, it)) },
                        icon = Icons.Outlined.SubdirectoryArrowRight,
                        subtitle = rule.group.ifEmpty { null },
                        modifier = Modifier.tag(TextReplaceSettingsTags.rule(rule.id)),
                    )
                }
            }
        }
        SettingsRow(
            label = stringResource(R.string.textreplace_sheet_manage),
            icon = Icons.Outlined.Tune,
            onClick = onManage,
            isLast = true,
            modifier = Modifier.tag(TextReplaceSettingsTags.MANAGE),
        )
    }
}

internal object TextReplaceSettingsTags {
    const val ROW = "reader_settings_text_replace"
    const val APPLY = "reader_sheet_replace_apply"
    const val MANAGE = "reader_sheet_replace_manage"

    fun rule(id: String): String = "reader_sheet_replace_rule_$id"
}
