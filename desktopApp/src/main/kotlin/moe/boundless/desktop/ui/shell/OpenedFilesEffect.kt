package moe.boundless.desktop.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.LocalOpenedFiles
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import java.nio.file.Path

/** The sentence for a file Explorer opened with the app. */
internal fun openedFileNotice(file: Path): String = "Inkstone does not open files like ${file.fileName}: it reads from its extensions."

/**
 * A comic or a book opened with the app from Explorer takes the reader to Local Files and says which file it was. The file stays on
 * [LocalOpenedFiles] until the page that imports takes it.
 */
@Composable
internal fun OpenedFilesEffect() {
    val files = LocalOpenedFiles.current
    val navigator = LocalNavigator.current
    val notices = LocalNotices.current
    val pending by files.pending.collectAsState()
    LaunchedEffect(pending) {
        val newest = pending.lastOrNull() ?: return@LaunchedEffect
        if (navigator.top != Route.LocalFiles) navigator.push(Route.LocalFiles)
        notices(openedFileNotice(newest))
    }
}
