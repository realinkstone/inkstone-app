package moe.boundless.desktop.ui.local

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import kotlinx.coroutines.launch
import moe.boundless.desktop.platform.DesktopFolderBackend
import moe.boundless.desktop.platform.DesktopFolders
import moe.boundless.desktop.ui.LocalDesktopPaths
import moe.boundless.desktop.ui.common.LocalFilePicker
import moe.boundless.desktop.ui.nav.LocalNavigator
import moe.boundless.desktop.ui.nav.Route
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.feature.settings.local.LocalFilesEvent
import moe.boundless.feature.settings.local.LocalFilesViewModel
import moe.boundless.feature.settings.local.folders.FolderPick
import moe.boundless.feature.settings.local.folders.FolderPickKind
import moe.boundless.feature.settings.local.folders.LibraryFoldersViewModel
import moe.boundless.ui.app.settings.local.LibraryFolderPick
import moe.boundless.ui.app.settings.local.LocalFilesNotice
import java.awt.datatransfer.DataFlavor
import java.io.File
import java.nio.file.Path
import moe.boundless.ui.app.settings.local.LocalFilesScreen as MintLocalFilesScreen

/**
 * The Local Files page: the shared Mint screen. Import comics and books from files or a folder (the file dialog, or a drop on the
 * page), the folders that are watched, and the titles that came in. A picked file is copied into the scratch folder first, because
 * the importer deletes what it is given.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
internal fun LocalFilesScreen() {
    val holder = rememberHolder<LocalFilesViewModel>()
    val folderHolder = rememberHolder<LibraryFoldersViewModel>()
    val state by holder.state.collectAsState()
    val folders by folderHolder.state.collectAsState()
    val send = remember(holder) { { event: LocalFilesEvent -> holder.onEvent(event) } }
    val navigator = LocalNavigator.current
    val picker = LocalFilePicker.current
    val scope = rememberCoroutineScope()
    val scratch = DesktopFolders.scratch(LocalDesktopPaths.current).resolve("local-import")
    var preparing by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<LocalFilesNotice?>(null) }
    var libraryPick by remember { mutableStateOf<LibraryFolderPick?>(null) }

    val import: (ImportPick) -> Unit = { pick ->
        scope.launch {
            when (pick) {
                is ImportPick.Files -> {
                    preparing = true
                    val staged = LocalImports.stage(pick.paths, scratch)
                    preparing = false
                    if (staged.isEmpty()) notice = LocalFilesNotice.PickFailed else send(LocalFilesEvent.FilesPicked(staged))
                }

                // A folder is read where it lies, so the importer must leave it alone: it is not a temporary copy.
                is ImportPick.Folder -> {
                    val name = pick.path.fileName?.toString() ?: pick.path.toString()
                    send(LocalFilesEvent.FolderPicked(name, pick.path.toString(), temporary = false))
                }

                ImportPick.None -> {}
            }
        }
    }
    val onDropped: (List<Path>) -> Unit = { paths -> import(LocalImports.sort(paths)) }
    val target =
        remember(onDropped) {
            object : DragAndDropTarget {
                override fun onDrop(event: DragAndDropEvent): Boolean {
                    val transferable = event.awtTransferable
                    if (!transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) return false
                    val files = (transferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<*>).orEmpty().filterIsInstance<File>()
                    onDropped(files.map { it.toPath() })
                    return files.isNotEmpty()
                }
            }
        }
    SettingsMintPage { padding, animate, onBack ->
        MintLocalFilesScreen(
            state = state,
            folders = folders,
            onEvent = send,
            onFolderEvent = { folderHolder.onEvent(it) },
            preparing = preparing,
            notice = notice,
            onNoticeShown = { notice = null },
            libraryPick = libraryPick,
            onLibraryPickHandled = { libraryPick = null },
            onPickFiles = {
                scope.launch {
                    val chosen = picker.openFiles(LocalFilesText.PICK_FILES, IMPORT_EXTENSIONS)
                    if (chosen.isNotEmpty()) import(ImportPick.Files(chosen))
                }
            },
            onPickFolder = { scope.launch { picker.openFolder(LocalFilesText.PICK_FOLDER)?.let { import(ImportPick.Folder(it)) } } },
            onPickLibraryFolder = { reconnectId ->
                scope.launch {
                    val chosen = picker.openFolder(LocalFilesText.FOLDERS_PICK) ?: return@launch
                    libraryPick = LibraryFolderPick(chosen.toPick(), reconnectId)
                }
            },
            onOpenSeries = { source, id -> navigator.push(Route.Series(source, id)) },
            onOpenStorage = { navigator.push(Route.Storage) },
            onBack = onBack,
            modifier =
                Modifier.dragAndDropTarget(
                    shouldStartDragAndDrop = { it.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) },
                    target = target,
                ),
            contentPadding = padding,
            animate = animate,
        )
    }
}

private fun Path.toPick(): FolderPick {
    val grant = DesktopFolderBackend.grantOf(this)
    return FolderPick(
        name = grant.name,
        kind = FolderPickKind.Path,
        uri = grant.uri,
        bookmark = null,
        identityKey = grant.identityKey,
        displayPath = grant.displayPath,
    )
}
