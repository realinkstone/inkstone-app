package moe.boundless.desktop.ui.downloads

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.downloads.DownloadPaths
import moe.boundless.desktop.platform.ExternalLinks
import moe.boundless.desktop.ui.LocalDesktopPaths
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.MintPushed
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.feature.downloads.export.ExportTarget
import moe.boundless.feature.downloads.screen.DownloadQueueDestination
import moe.boundless.feature.downloads.screen.DownloadQueueEvent
import moe.boundless.feature.downloads.screen.DownloadQueueViewModel
import moe.boundless.feature.downloads.screen.DownloadsDestination
import moe.boundless.feature.downloads.screen.DownloadsEvent
import moe.boundless.feature.downloads.screen.DownloadsViewModel
import moe.boundless.ui.app.downloads.DownloadQueueScreen
import moe.boundless.ui.app.downloads.DownloadsScreen
import java.nio.file.Path
import java.text.DecimalFormat

/** The Downloads page: connects the shared holder to the Mint Downloads. An artifact opens as the Mint export sheet over it. */
@Composable
internal fun DownloadsScreen() {
    val holder = rememberHolder<DownloadsViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: DownloadsEvent -> holder.onEvent(event) } }
    val navigator = LocalNavigator.current
    val notices = LocalNotices.current
    val paths = LocalDesktopPaths.current
    var exporting by remember { mutableStateOf<ExportTarget?>(null) }
    LaunchedEffect(state.navRequest?.id) {
        val request = state.navRequest ?: return@LaunchedEffect
        when (val destination = request.destination) {
            DownloadsDestination.Queue -> navigator.push(Route.DownloadQueue)
            is DownloadsDestination.Series -> navigator.push(Route.Series(destination.series.sourceId, destination.series.mangaId))
        }
        send(DownloadsEvent.NavHandled(request.id))
    }
    MintPushed { padding, animate ->
        DownloadsScreen(
            state = state,
            onEvent = send,
            onBack = { navigator.pop() },
            bytes = ::byteText,
            onOpenFolder = { if (!ExternalLinks.open(paths.downloadsDirectory)) notices(ArtifactText.FOLDER_FAILED) },
            onExport = { exporting = ExportTarget(it.series, it.title, it.coverUrl, isNovel = it.isNovel) },
            contentPadding = padding,
            animate = animate,
            onShowFolder = { series ->
                if (!ExternalLinks.open(titleFolder(paths.downloadsDirectory, series))) notices(ArtifactText.FOLDER_FAILED)
            },
        )
    }
    exporting?.let { target -> ArtifactDialog(target, onDismiss = { exporting = null }) }
}

/** The Download Queue page: connects the shared holder to the Mint queue. */
@Composable
internal fun DownloadQueueScreen() {
    val holder = rememberHolder<DownloadQueueViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: DownloadQueueEvent -> holder.onEvent(event) } }
    val navigator = LocalNavigator.current
    LaunchedEffect(state.navRequest?.id) {
        val request = state.navRequest ?: return@LaunchedEffect
        when (val destination = request.destination) {
            is DownloadQueueDestination.Series -> navigator.push(Route.Series(destination.series.sourceId, destination.series.mangaId))
        }
        send(DownloadQueueEvent.NavHandled(request.id))
    }
    MintPushed { padding, animate ->
        DownloadQueueScreen(state, send, onBack = { navigator.pop() }, contentPadding = padding, animate = animate)
    }
}

/** A size the way the file manager says it: bytes, then KB, MB and GB with one decimal. */
internal fun byteText(bytes: Long): String {
    if (bytes < 1000) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes / 1000.0
    var unit = 0
    while (value >= 1000 && unit < units.lastIndex) {
        value /= 1000
        unit++
    }
    return DecimalFormat(if (value < 10) "0.0" else "0").format(value) + " " + units[unit]
}

/** The folder the chapters of [series] are saved in: downloads, then the source, then the title. */
private fun titleFolder(
    root: Path,
    series: SeriesRef,
): Path = root.resolve(DownloadPaths.sanitizeSegment(series.sourceId)).resolve(DownloadPaths.sanitizeSegment(series.mangaId))
