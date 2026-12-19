package moe.boundless.desktop.ui.storage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import moe.boundless.desktop.platform.DesktopFolders
import moe.boundless.desktop.platform.DesktopPaths
import moe.boundless.desktop.platform.ExternalLinks
import moe.boundless.desktop.ui.LocalDesktopPaths
import moe.boundless.desktop.ui.LocalImageLoader
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.LocalShortcuts
import moe.boundless.desktop.ui.Shortcut
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.feature.settings.storage.StorageEvent
import moe.boundless.feature.settings.storage.StorageViewModel
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSection
import java.nio.file.Files
import java.nio.file.Path
import moe.boundless.ui.app.settings.storage.StorageScreen as MintStorageScreen

/** A folder the page lists: what it holds, and where it is. */
internal class StorageFolder(
    val label: String,
    val path: Path,
)

/** The folders of the install in the order the page lists them. */
internal fun storageFolders(paths: DesktopPaths): List<StorageFolder> =
    listOf(
        StorageFolder(StorageText.FOLDER_DATA, paths.dataDirectory),
        StorageFolder(StorageText.FOLDER_DOWNLOADS, paths.downloadsDirectory),
        StorageFolder(StorageText.FOLDER_IMPORTS, DesktopFolders.imports(paths)),
        StorageFolder(StorageText.FOLDER_CACHE, paths.cacheDirectory),
        StorageFolder(StorageText.FOLDER_BACKUPS, DesktopFolders.snapshots(paths)),
        StorageFolder(StorageText.FOLDER_LOGS, paths.logsDirectory),
    )

/** The Storage page: the shared Mint screen, then the real folders of this install, each one opens in the file manager. F5 measures again. */
@Composable
internal fun StorageScreen() {
    val holder = rememberHolder<StorageViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: StorageEvent -> holder.onEvent(event) } }
    val paths = LocalDesktopPaths.current
    val notices = LocalNotices.current
    val loader = LocalImageLoader.current
    val shortcuts = LocalShortcuts.current
    val sendNow by rememberUpdatedState(send)
    val folders = remember(paths) { storageFolders(paths) }

    LaunchedEffect(shortcuts) { shortcuts.events.collect { if (it == Shortcut.Refresh) sendNow(StorageEvent.Refresh) } }
    // The pictures held in memory go with the files, so a cleared cache shows as cleared.
    var wasClearing by remember { mutableStateOf(false) }
    LaunchedEffect(state.isClearing) {
        if (wasClearing && !state.isClearing) loader?.trimMemory()
        wasClearing = state.isClearing
    }
    SettingsMintPage { padding, animate, onBack ->
        MintStorageScreen(state, send, onBack, contentPadding = padding, animate = animate) {
            MintActionRow("Measure again", { send(StorageEvent.Refresh) })
            MintSection(StorageText.FOLDERS)
            for (folder in folders) {
                MintActionRow(
                    folder.label,
                    {
                        runCatching { Files.createDirectories(folder.path) }
                        if (!ExternalLinks.open(folder.path)) notices(StorageText.FOLDER_FAILED)
                    },
                    trailing = "→",
                    note = folder.path.toString(),
                )
            }
            MintBody("Where Inkstone keeps its files on this PC.", color = MintColors.Dim)
        }
    }
}
