package moe.boundless.kmp.reader.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import moe.boundless.feature.reader.settings.ReadingSettingsEvent
import moe.boundless.feature.reader.settings.SettingRow
import moe.boundless.kmp.R
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.reader.common.ReaderStrings
import moe.boundless.kmp.ui.MintHost
import moe.boundless.kmp.ui.tag
import moe.boundless.ui.mint.MintOptionRow
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MonoLabel

private const val DISABLED_ALPHA = 0.38f

/**
 * The floating button picker: every button the reader can pin, the picked ones numbered in pick order, at most `row.max` of them.
 * Once the limit is reached the unpicked ones wait until one is removed.
 */
@Composable
internal fun FloatingButtonsSheet(
    row: SettingRow.FloatingButtons,
    onEvent: (ReadingSettingsEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    val choices = remember(row.picks, row.max) { FloatingRules.choices(row.picks, row.max) }
    MintHost {
        MintSheet(
            onDismiss = onDismiss,
            modifier = Modifier.tag(ReaderSettingsTags.FLOATING_SHEET),
            title = rowTitle(row.id, sheet = false),
            animate = !rememberReduceMotion(),
        ) {
            for (choice in choices) {
                key(choice.button) {
                    Box(Modifier.alpha(if (choice.enabled) 1f else DISABLED_ALPHA)) {
                        MintOptionRow(
                            text = stringResource(ReaderStrings.of(choice.button)),
                            chosen = choice.picked,
                            onChoose = { if (choice.enabled) onEvent(ReadingSettingsEvent.ToggleFloatingButton(choice.button)) },
                            modifier = Modifier.tag(ReaderSettingsTags.floatingButton(choice.button)),
                            trailing = if (choice.picked) choice.order.toString() else null,
                        )
                    }
                }
            }
            if (FloatingRules.isFull(row.picks, row.max)) {
                MonoLabel(
                    stringResource(R.string.reader_settings_ui_floating_full),
                    Modifier.padding(top = 12.dp).tag(ReaderSettingsTags.FLOATING_FULL),
                )
            }
        }
    }
}
