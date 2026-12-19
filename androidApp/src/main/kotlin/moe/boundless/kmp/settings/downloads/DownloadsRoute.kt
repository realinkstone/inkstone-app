package moe.boundless.kmp.settings.downloads

import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.downloads.export.ExportTarget
import moe.boundless.feature.downloads.screen.DownloadsDestination
import moe.boundless.feature.downloads.screen.DownloadsEvent
import moe.boundless.feature.downloads.screen.DownloadsViewModel
import moe.boundless.kmp.export.ExportSheetHost
import moe.boundless.kmp.ui.MintPage
import moe.boundless.kmp.ui.components.NavRequestEffect
import moe.boundless.ui.app.downloads.DownloadsScreen
import org.koin.compose.viewmodel.koinViewModel

/** The Downloads page, pushed over the tabs from the More hub: the shared Mint screen over the shared [DownloadsViewModel]. */
@Composable
fun DownloadsRoute(
    onBack: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenSeries: (SeriesRef) -> Unit,
) {
    val viewModel = koinViewModel<DownloadsViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val openFolder = LocalOpenDownloadsFolder.current
    var exporting by remember { mutableStateOf<ExportTarget?>(null) }
    NavRequestEffect(
        request = state.navRequest,
        onHandled = { viewModel.onEvent(DownloadsEvent.NavHandled(it)) },
        perform = { destination ->
            when (destination) {
                DownloadsDestination.Queue -> onOpenQueue()
                is DownloadsDestination.Series -> onOpenSeries(destination.series)
            }
        },
    )
    MintPage { padding, animate ->
        DownloadsScreen(
            state = state,
            onEvent = viewModel::onEvent,
            onBack = onBack,
            bytes = { Formatter.formatShortFileSize(context, it) },
            onOpenFolder = openFolder,
            onExport = { exporting = ExportTarget(it.series, it.title, it.coverUrl, isNovel = it.isNovel) },
            contentPadding = padding,
            animate = animate,
        )
    }
    exporting?.let { target -> ExportSheetHost(target = target, onDismiss = { exporting = null }) }
}
