package moe.boundless.ui.app.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.feature.reader.settings.ReadingSettingsEvent
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.reader.settings.ReadingSettingsSurface
import moe.boundless.feature.reader.settings.ReadingSettingsUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.reader_quick_all
import moe.boundless.ui.app.resources.reader_quick_comic
import moe.boundless.ui.app.resources.reader_quick_done
import moe.boundless.ui.app.resources.reader_quick_novel
import moe.boundless.ui.app.settings.reading.ReadingSettingsRows
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintSpinner
import org.jetbrains.compose.resources.stringResource

/** Test tags of the quick settings sheet. */
public object QuickSettingsTags {
    public const val SHEET: String = "reader_quick_settings"
    public const val ALL: String = "reader_quick_all"
}

/**
 * The reader's quick settings in Mint: the rows of [state] (made for the title's quick sheet surface) under the kind's name, and the
 * All reading settings button that asks the reader for the full page. [onClose] closes it.
 */
@Composable
public fun MintQuickSettingsSheet(
    state: ReadingSettingsUiState,
    onEvent: (ReadingSettingsEvent) -> Unit,
    onAll: () -> Unit,
    onManageRules: () -> Unit,
    onClose: () -> Unit,
    animate: Boolean = true,
) {
    val title =
        stringResource(
            if (state.kind ==
                ReadingSettingsKind.Novels
            ) {
                Res.string.reader_quick_novel
            } else {
                Res.string.reader_quick_comic
            },
        )
    MintSheet(onClose, Modifier.testTag(QuickSettingsTags.SHEET), title, stringResource(Res.string.reader_quick_done), animate) {
        // The rows come from the stored document, so until it is read they would show defaults it may not hold.
        if (!state.isLoaded) {
            Box(Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
            return@MintSheet
        }
        ReadingSettingsRows(state, onEvent, onManageRules, animate)
        if (state.surface is ReadingSettingsSurface.QuickSheet) {
            MintButton(
                stringResource(Res.string.reader_quick_all),
                onAll,
                Modifier.padding(top = 20.dp, bottom = 8.dp).testTag(QuickSettingsTags.ALL),
            )
        }
    }
}
