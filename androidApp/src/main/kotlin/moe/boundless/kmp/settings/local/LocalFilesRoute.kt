package moe.boundless.kmp.settings.local

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.model.SeriesRef
import moe.boundless.data.local.folders.FolderGrant
import moe.boundless.data.local.format.FormatDetection
import moe.boundless.feature.settings.local.LocalFilesEvent
import moe.boundless.feature.settings.local.LocalFilesViewModel
import moe.boundless.feature.settings.local.PickedPath
import moe.boundless.feature.settings.local.folders.FolderPick
import moe.boundless.feature.settings.local.folders.FolderPickKind
import moe.boundless.feature.settings.local.folders.LibraryFoldersViewModel
import moe.boundless.kmp.local.SafFolderBackend
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.local.LibraryFolderPick
import moe.boundless.ui.app.settings.local.LocalFilesNotice
import moe.boundless.ui.app.settings.local.LocalFilesScreen
import org.koin.compose.viewmodel.koinViewModel
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

private const val IMPORT_DIRECTORY = "local-import"

/**
 * The Local Files page over the shared Mint [LocalFilesScreen]. The system pickers stay here: each pick is copied into the cache
 * under its own name and given to the holder as a path, which the importer deletes when it is done; a library folder is a read grant
 * that survives restarts. [onOpenSeries] opens an imported title's page.
 */
@Composable
fun LocalFilesRoute(
    onBack: () -> Unit,
    onOpenSeries: (SeriesRef) -> Unit,
    onOpenStorage: () -> Unit,
) {
    val viewModel = koinViewModel<LocalFilesViewModel>()
    val folders = koinViewModel<LibraryFoldersViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val folderState by folders.state.collectAsStateWithLifecycle()
    val onEvent: (LocalFilesEvent) -> Unit = remember(viewModel) { viewModel::onEvent }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preparing by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<LocalFilesNotice?>(null) }
    var libraryPick by remember { mutableStateOf<LibraryFolderPick?>(null) }
    var reconnecting by remember { mutableStateOf<String?>(null) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) {
                scope.launch {
                    preparing = true
                    val copies = uris.mapNotNull { copyToCache(context, it) }
                    preparing = false
                    if (copies.isEmpty()) notice = LocalFilesNotice.PickFailed else onEvent(LocalFilesEvent.FilesPicked(copies))
                }
            }
        }
    val folderPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
            if (tree != null) {
                scope.launch {
                    preparing = true
                    val folder = copyTreeToCache(context, tree)
                    preparing = false
                    if (folder == null) notice = LocalFilesNotice.PickFailed else onEvent(folder)
                }
            }
        }
    val libraryPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
            val target = reconnecting
            reconnecting = null
            if (tree != null) {
                val grant = SafFolderBackend.grantOf(context, tree)
                if (grant == null) notice = LocalFilesNotice.FolderFailed else libraryPick = LibraryFolderPick(grant.toPick(), target)
            }
        }
    MintPage { padding, animate ->
        LocalFilesScreen(
            state = state,
            folders = folderState,
            onEvent = onEvent,
            onFolderEvent = folders::onEvent,
            preparing = preparing,
            notice = notice,
            onNoticeShown = { notice = null },
            libraryPick = libraryPick,
            onLibraryPickHandled = { libraryPick = null },
            onPickFiles = { picker.launch(arrayOf("*/*")) },
            onPickFolder = { folderPicker.launch(null) },
            onPickLibraryFolder = { id ->
                reconnecting = id
                libraryPicker.launch(null)
            },
            onOpenSeries = { source, id -> onOpenSeries(SeriesRef(source, id)) },
            onOpenStorage = onOpenStorage,
            onBack = onBack,
            contentPadding = padding,
            animate = animate,
        )
    }
}

private fun FolderGrant.toPick() =
    FolderPick(
        name = name,
        kind = FolderPickKind.Tree,
        uri = uri,
        bookmark = bookmark,
        identityKey = identityKey,
        displayPath = displayPath,
    )

// Copies a picked folder into the cache with the structure it has, keeping only what an import can read, where the importer scans it
// and then deletes it. Null when the folder could not be read at all.
private suspend fun copyTreeToCache(
    context: Context,
    tree: Uri,
): LocalFilesEvent.FolderPicked? =
    withContext(Dispatchers.IO) {
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val name = documentName(context, DocumentsContract.buildDocumentUriUsingTree(tree, rootId)) ?: "Folder"
        val directory = File(File(context.cacheDir, IMPORT_DIRECTORY), UUID.randomUUID().toString()).apply { mkdirs() }
        try {
            copyChildren(context, tree, rootId, directory)
            LocalFilesEvent.FolderPicked(name, directory.absolutePath)
        } catch (e: CancellationException) {
            // The page was left while the folder was copied: the copy stops and what it made goes.
            directory.deleteRecursively()
            throw e
        } catch (e: IOException) {
            directory.deleteRecursively()
            null
        } catch (e: SecurityException) {
            directory.deleteRecursively()
            null
        } catch (e: IllegalArgumentException) {
            directory.deleteRecursively()
            null
        }
    }

private suspend fun copyChildren(
    context: Context,
    tree: Uri,
    documentId: String,
    into: File,
) {
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
    val columns =
        arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
        )
    context.contentResolver.query(children, columns, null, null, null)?.use { cursor ->
        while (cursor.moveToNext()) {
            val id = cursor.getString(0)
            val childName = cursor.getString(1).orEmpty().replace('/', '_')
            if (childName.isEmpty() || childName.startsWith(".")) continue
            if (cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                copyChildren(context, tree, id, File(into, childName).apply { mkdirs() })
            } else if (FormatDetection.isImportCandidate(childName)) {
                // A folder of many gigabytes would fill the device before the import even began: it stops short of the last of it.
                val size = cursor.getLong(SIZE_COLUMN)
                if (size > 0L && size > into.usableSpace - KEEP_FREE_BYTES) throw IOException("Not enough free space to copy $childName")
                val input = context.contentResolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, id)) ?: continue
                input.use { source -> File(into, childName).outputStream().use { sink -> copyCancellable(source, sink) } }
            }
        }
    }
}

private fun documentName(
    context: Context,
    uri: Uri,
): String? =
    try {
        context.contentResolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    } catch (e: SecurityException) {
        null
    }

// Copies a picked document into the cache under the name it has, where the importer reads it and then deletes it.
private suspend fun copyToCache(
    context: Context,
    uri: Uri,
): PickedPath? =
    withContext(Dispatchers.IO) {
        val name = displayName(context, uri) ?: "file"
        val directory = File(File(context.cacheDir, IMPORT_DIRECTORY), UUID.randomUUID().toString()).apply { mkdirs() }
        val target = File(directory, name.replace('/', '_'))
        try {
            val input = context.contentResolver.openInputStream(uri) ?: return@withContext null
            input.use { source -> target.outputStream().use { sink -> copyCancellable(source, sink) } }
            PickedPath(name, target.absolutePath)
        } catch (e: CancellationException) {
            directory.deleteRecursively()
            throw e
        } catch (e: IOException) {
            target.delete()
            null
        } catch (e: SecurityException) {
            target.delete()
            null
        }
    }

private fun displayName(
    context: Context,
    uri: Uri,
): String? =
    try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: uri.lastPathSegment?.substringAfterLast('/')
    } catch (e: SecurityException) {
        null
    }

// A copy that stops between two chunks when the page that asked for it goes, where `copyTo` ran to the end of a file of any size.
private suspend fun copyCancellable(
    source: InputStream,
    sink: OutputStream,
) {
    val buffer = ByteArray(COPY_CHUNK)
    while (true) {
        currentCoroutineContext().ensureActive()
        val read = source.read(buffer)
        if (read < 0) break
        sink.write(buffer, 0, read)
    }
}

private const val SIZE_COLUMN = 3
private const val COPY_CHUNK = 64 * 1024
private const val KEEP_FREE_BYTES = 200L * 1024 * 1024
