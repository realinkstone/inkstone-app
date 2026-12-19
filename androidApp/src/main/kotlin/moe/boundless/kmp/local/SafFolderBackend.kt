package moe.boundless.kmp.local

import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.data.local.folders.DEFAULT_MAX_FOLDER_ENTRIES
import moe.boundless.data.local.folders.FolderAccess
import moe.boundless.data.local.folders.FolderAccessError
import moe.boundless.data.local.folders.FolderAccessException
import moe.boundless.data.local.folders.FolderBackend
import moe.boundless.data.local.folders.FolderEntry
import moe.boundless.data.local.folders.FolderGrant
import moe.boundless.data.local.folders.FolderKind
import moe.boundless.data.local.folders.FolderListing
import moe.boundless.data.local.folders.MAX_FOLDER_DEPTH
import moe.boundless.data.local.folders.StagedFile
import moe.boundless.data.local.folders.WatchedFolder
import okio.Path.Companion.toPath
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Watched folders on Android: a Storage Access Framework tree with a persisted read grant, listed and read through
 * `DocumentsContract`. Nothing is requested beyond the grant the reader gave by choosing the folder, and nothing in the folder is
 * ever written. A file is copied to the cache to be read, and the copy goes when the import is done with it.
 */
internal class SafFolderBackend(
    private val context: Context,
) : FolderBackend {
    private val resolver get() = context.contentResolver

    override suspend fun open(folder: WatchedFolder): FolderAccess =
        withContext(Dispatchers.IO) {
            sweepStaged(context)
            val tree = Uri.parse(folder.uri)
            if (resolver.persistedUriPermissions.none { it.uri == tree && it.isReadPermission }) {
                throw FolderAccessException(FolderAccessError.Revoked, "Access to this folder was revoked.")
            }
            val treeId = DocumentsContract.getTreeDocumentId(tree)
            if (tree.authority == EXTERNAL_STORAGE && volumeMissing(context, treeId)) {
                throw FolderAccessException(FolderAccessError.NotFound, "The drive or SD card this folder is on is not connected.")
            }
            val root = DocumentsContract.buildDocumentUriUsingTree(tree, treeId)
            try {
                // A storage provider that is going away can hold a query for a long time; the folder is then reported as not found.
                val found =
                    withTimeoutOrNull(OPEN_TIMEOUT_MS) {
                        resolver.query(root, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null).use { cursor ->
                            cursor != null && cursor.moveToFirst()
                        }
                    }
                if (found != true) {
                    throw FolderAccessException(
                        FolderAccessError.NotFound,
                        "The folder could not be found. It may have moved, or its drive or SD card is disconnected.",
                    )
                }
            } catch (denied: SecurityException) {
                throw FolderAccessException(FolderAccessError.Revoked, "Access to this folder was revoked.")
            } catch (gone: IllegalArgumentException) {
                throw FolderAccessException(FolderAccessError.NotFound, "The folder could not be found.")
            }
            SafAccess(context, tree)
        }

    override suspend fun forget(folder: WatchedFolder) {
        withContext(Dispatchers.IO) {
            runCatching { resolver.releasePersistableUriPermission(Uri.parse(folder.uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
    }

    companion object {
        private val swept =
            java.util.concurrent.atomic
                .AtomicBoolean(false)

        /**
         * Copies of files an earlier run staged and never removed (it died while reading one). Once per start, before this run stages
         * any: left alone, each start that dies on a big file would add another copy until the storage is full.
         */
        private fun sweepStaged(context: Context) {
            if (swept.compareAndSet(false, true)) runCatching { File(context.cacheDir, STAGE_DIR).deleteRecursively() }
        }

        const val STAGE_DIR = "folder-stage"
        private const val OPEN_TIMEOUT_MS = 15_000L
        private const val EXTERNAL_STORAGE = "com.android.externalstorage.documents"

        /** A folder on a removable volume (`1234-ABCD:Comics`) whose volume is known to the system and not mounted. */
        private fun volumeMissing(
            context: Context,
            documentId: String,
        ): Boolean {
            val volume = documentId.substringBefore(':')
            if (volume.equals("primary", ignoreCase = true) || volume.equals("home", ignoreCase = true)) return false
            val manager = context.getSystemService(android.os.storage.StorageManager::class.java) ?: return false
            val found = manager.storageVolumes.firstOrNull { it.uuid.equals(volume, ignoreCase = true) } ?: return true
            return found.state != android.os.Environment.MEDIA_MOUNTED && found.state != android.os.Environment.MEDIA_MOUNTED_READ_ONLY
        }

        /** Keeps the grant across restarts and builds what the list stores. Called with the tree the reader chose. */
        fun grantOf(
            context: Context,
            tree: Uri,
        ): FolderGrant? {
            try {
                context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                return null
            }
            val documentId = DocumentsContract.getTreeDocumentId(tree)
            val name = displayName(context, tree, documentId) ?: documentId.substringAfterLast('/').substringAfter(':').ifEmpty { "Folder" }
            return FolderGrant(name, FolderKind.Tree, tree.toString(), null, documentId, displayPath(documentId))
        }

        private fun displayName(
            context: Context,
            tree: Uri,
            documentId: String,
        ): String? =
            try {
                val document = DocumentsContract.buildDocumentUriUsingTree(tree, documentId)
                val columns = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                context.contentResolver.query(document, columns, null, null, null).use { cursor ->
                    if (cursor != null && cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
                }
            } catch (_: Exception) {
                null
            }

        /** `primary:Comics/Manga` read as a place: the internal storage, or the SD card's volume id, then the folders. */
        private fun displayPath(documentId: String): String {
            val volume = documentId.substringBefore(':')
            val path = documentId.substringAfter(':', "")
            val place = if (volume.equals("primary", ignoreCase = true)) "Internal storage" else volume
            return if (path.isEmpty()) place else "$place/$path"
        }
    }
}

private class SafAccess(
    private val context: Context,
    private val tree: Uri,
) : FolderAccess {
    override val refreshed: FolderGrant? = null

    private val resolver get() = context.contentResolver

    override suspend fun list(
        maxDepth: Int,
        maxEntries: Int,
    ): FolderListing =
        withContext(Dispatchers.IO) {
            val entries = ArrayList<FolderEntry>()
            val incomplete = LinkedHashSet<String>()
            val queue = ArrayDeque<Pair<String, String>>()
            queue.add(DocumentsContract.getTreeDocumentId(tree) to "")
            while (queue.isNotEmpty()) {
                val (documentId, relative) = queue.removeFirst()
                val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId)
                val cursor =
                    try {
                        resolver.query(children, COLUMNS, null, null, null)
                    } catch (denied: SecurityException) {
                        throw FolderAccessException(FolderAccessError.Revoked, "Access to this folder was revoked.")
                    } catch (failure: Exception) {
                        null
                    }
                if (cursor == null) {
                    if (relative.isEmpty()) throw FolderAccessException(FolderAccessError.Io, "The folder could not be listed.")
                    incomplete += relative
                    continue
                }
                cursor.use {
                    while (it.moveToNext()) {
                        val name = it.getString(NAME) ?: continue
                        if (name.isEmpty() || name.startsWith(".")) continue
                        val childRelative = if (relative.isEmpty()) name else "$relative/$name"
                        val isDirectory = it.getString(MIME) == DocumentsContract.Document.MIME_TYPE_DIR
                        val childId = it.getString(ID) ?: continue
                        entries +=
                            FolderEntry(
                                childRelative,
                                if (isDirectory) 0L else it.getLongOrZero(SIZE),
                                it.getLongOrZero(MODIFIED),
                                isDirectory,
                                childId,
                            )
                        if (isDirectory && childRelative.split('/').size <= maxDepth) queue.add(childId to childRelative)
                        if (entries.size >= maxEntries) return@withContext FolderListing(entries, incomplete, truncated = true)
                    }
                }
            }
            FolderListing(entries, incomplete)
        }

    override suspend fun stage(entry: FolderEntry): StagedFile =
        withContext(Dispatchers.IO) {
            val documentId = entry.ref ?: throw FolderAccessException(FolderAccessError.Io, "The file could not be read from the folder.")
            val document = DocumentsContract.buildDocumentUriUsingTree(tree, documentId)
            val needed = entry.size + SPARE_BYTES
            if (context.cacheDir.usableSpace < needed) {
                throw FolderAccessException(FolderAccessError.Io, "There is not enough free space to read this file from the folder.")
            }
            val directory = File(context.cacheDir, "${SafFolderBackend.STAGE_DIR}/${UUID.randomUUID()}").apply { mkdirs() }
            val target = File(directory, entry.name.replace('/', '_').ifEmpty { "file" })
            try {
                (resolver.openInputStream(document) ?: throw IOException("The file could not be opened.")).use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            } catch (denied: SecurityException) {
                directory.deleteRecursively()
                throw FolderAccessException(FolderAccessError.Revoked, "Access to this folder was revoked.")
            } catch (failure: IOException) {
                directory.deleteRecursively()
                throw FolderAccessException(FolderAccessError.Io, "The file could not be read from the folder.")
            }
            StagedFile(target.absolutePath.toPath()) { withContext(Dispatchers.IO) { directory.deleteRecursively() } }
        }

    override suspend fun close() = Unit

    private fun Cursor.getLongOrZero(column: Int): Long = if (isNull(column)) 0L else getLong(column)

    private companion object {
        val COLUMNS =
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            )
        const val SPARE_BYTES = 64L * 1024 * 1024
        const val ID = 0
        const val NAME = 1
        const val MIME = 2
        const val SIZE = 3
        const val MODIFIED = 4
    }
}
