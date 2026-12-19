package moe.boundless.kmp.export

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.downloads.export.ExportEvent
import moe.boundless.feature.downloads.export.ExportPhase
import moe.boundless.feature.downloads.export.ExportTarget
import moe.boundless.feature.downloads.export.ExportViewModel
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.ui.app.export.ExportSheet
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.random.Random

/**
 * The shared Mint export sheet for one title, with its holder for as long as it is shown. Closing stops a running export and deletes
 * its files; the share sheet opens by itself once the files are ready.
 */
@Composable
internal fun ExportSheetHost(
    target: ExportTarget,
    onDismiss: () -> Unit,
) {
    // One holder per opening, so a second export starts from the choice.
    val nonce = rememberSaveable { Random.nextLong() }
    val viewModel = koinViewModel<ExportViewModel>(key = "export-${target.series}-$nonce", parameters = { parametersOf(target) })
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val close: () -> Unit = {
        viewModel.onEvent(ExportEvent.Release)
        onDismiss()
    }
    LaunchedEffect(state.phase) {
        if (state.phase == ExportPhase.Done) shareExport(context, state.files)
    }
    MintHost {
        ExportSheet(state, viewModel::onEvent, { shareExport(context, state.files) }, close, animate = !rememberReduceMotion())
    }
}
