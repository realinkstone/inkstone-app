package moe.boundless.kmp.reader.sheets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.settings.ReadingSettingsSurface
import moe.boundless.feature.reader.settings.ReadingSettingsViewModel
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.ui.app.reader.MintQuickSettingsSheet
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * The quick settings sheet in Mint, over a holder made for [ReadingSettingsSurface.QuickSheet] of the title, so the reading mode and
 * the colour filter rows apply to this title, and the first sections are Rotation and Privacy.
 */
@Composable
internal fun QuickSettingsSheet(
    kind: ReaderKind?,
    series: SeriesRef,
    onEvent: (ReaderEvent) -> Unit,
) {
    val settingsKind = SheetLayoutRules.settingsKind(kind)
    val surface = remember(series) { ReadingSettingsSurface.QuickSheet(series) }
    val viewModel =
        koinViewModel<ReadingSettingsViewModel>(
            key = "reader_quick_${series.sourceId}_${series.mangaId}_${settingsKind.name}",
            parameters = { parametersOf(settingsKind, surface) },
        )
    val state by viewModel.state.collectAsStateWithLifecycle()
    MintHost {
        MintQuickSettingsSheet(
            state = state,
            onEvent = viewModel::onEvent,
            onAll = { onEvent(ReaderEvent.OpenReadingSettings) },
            onManageRules = { onEvent(ReaderEvent.OpenTextReplace) },
            onClose = { onEvent(ReaderEvent.CloseSheet) },
            animate = !rememberReduceMotion(),
        )
    }
}
