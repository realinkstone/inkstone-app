package moe.boundless.desktop.ui.backup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.desktop.platform.DesktopFolders
import moe.boundless.desktop.platform.ExternalLinks
import moe.boundless.desktop.ui.LocalDesktopPaths
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.common.LocalFilePicker
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.feature.backup.BackupDirectories
import moe.boundless.feature.backup.screen.BackupEvent
import moe.boundless.feature.backup.screen.BackupViewModel
import moe.boundless.ui.mint.MintActionRow
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import moe.boundless.ui.app.settings.pages.BackupScreen as MintBackupScreen

/**
 * The Backup and Restore page: the shared Mint screen. A file the reader picks is copied into the scratch folder, which the holder
 * reads and then deletes; a file the holder wants saved goes to a place the reader names.
 */
@Composable
internal fun BackupScreen() {
    val holder = rememberHolder<BackupViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: BackupEvent -> holder.onEvent(event) } }
    val picker = LocalFilePicker.current
    val notices = LocalNotices.current
    val scope = rememberCoroutineScope()
    val scratch = LocalKoin.current.get<BackupDirectories>().cache
    val snapshots = DesktopFolders.snapshots(LocalDesktopPaths.current)

    SettingsMintPage { padding, animate, onBack ->
        MintBackupScreen(
            state,
            send,
            formatTime = { text ->
                text.toLongOrNull()?.let { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it)) }.orEmpty()
            },
            onPickFile = {
                scope.launch {
                    val picked = picker.openFile(BackupText.IMPORT_TITLE) ?: return@launch
                    val copy = withContext(Dispatchers.IO) { copyIntoScratch(picked, scratch.toString()) }
                    if (copy == null) notices(BackupText.IMPORT_FAILED) else send(BackupEvent.FilePicked(copy.toString()))
                }
            },
            onShareFile = { path, name ->
                scope.launch {
                    val target = picker.saveFile(BackupText.SAVE_TITLE, name) ?: return@launch
                    val saved =
                        withContext(Dispatchers.IO) {
                            runCatching { Files.copy(Path.of(path), target, StandardCopyOption.REPLACE_EXISTING) }.isSuccess
                        }
                    notices(if (saved) BackupText.SAVED else BackupText.SAVE_FAILED)
                }
            },
            onBack = onBack,
            contentPadding = padding,
            animate = animate,
        ) {
            MintActionRow(
                BackupText.SNAPSHOTS_FOLDER,
                { if (!ExternalLinks.open(snapshots)) notices(BackupText.FOLDER_FAILED) },
                trailing = "→",
            )
        }
    }
}

// Copies the picked file into the scratch folder, where the holder reads it and later deletes it. A failed copy leaves nothing.
private fun copyIntoScratch(
    source: Path,
    scratch: String,
): Path? {
    val folder = Path.of(scratch, "import")
    val target = folder.resolve("${UUID.randomUUID()}.tmp")
    return try {
        Files.createDirectories(folder)
        Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING)
        target
    } catch (e: java.io.IOException) {
        runCatching { Files.deleteIfExists(target) }
        null
    }
}
