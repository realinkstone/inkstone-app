package moe.boundless.data.local.folders

import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath

/** The most entries a scan reads from one folder. Past it the listing is cut short and absence proves nothing. */
public const val DEFAULT_MAX_FOLDER_ENTRIES: Int = 20_000

/** What a listing found. */
public class FolderListing(
    public val entries: List<FolderEntry>,
    /** Directories (relative paths, empty for the root) that could not be listed. */
    public val incompletePrefixes: Set<String> = emptySet(),
    /** The listing stopped at the entry cap, so absence proves nothing. */
    public val truncated: Boolean = false,
)

/** A readable local copy of a file inside a library folder. [dispose] removes the copy when it was made for the scan. */
public class StagedFile(
    public val path: Path,
    private val onDispose: suspend () -> Unit = {},
) {
    public suspend fun dispose() {
        onDispose()
    }
}

/** An open library folder: listed, and read file by file. */
public interface FolderAccess {
    public suspend fun list(
        maxDepth: Int = MAX_FOLDER_DEPTH,
        maxEntries: Int = DEFAULT_MAX_FOLDER_ENTRIES,
    ): FolderListing

    /** Makes [entry] readable as a plain file. Throws [FolderAccessException] when it cannot be read. */
    public suspend fun stage(entry: FolderEntry): StagedFile

    /** A newer grant the store should keep: a stale bookmark that was made again, or a folder that moved. Null when nothing changed. */
    public val refreshed: FolderGrant?

    public suspend fun close()
}

/** What each platform does for a folder it holds a grant to. Picking a folder is the screen's: it hands the result over as a [FolderGrant]. */
public interface FolderBackend {
    /** Opens the folder. Throws [FolderAccessException] when the grant was revoked, the folder is gone or it cannot be read. */
    public suspend fun open(folder: WatchedFolder): FolderAccess

    /** Lets go of the grant of a folder that is no longer watched. */
    public suspend fun forget(folder: WatchedFolder)
}

/**
 * A folder that is plain files below [root]: a path on a desktop, or a folder an Apple bookmark was opened to. [onClose] ends
 * whatever access was started to reach it. Hidden entries and links are not listed.
 */
public class PathFolderAccess(
    private val fileSystem: FileSystem,
    private val root: Path,
    override val refreshed: FolderGrant? = null,
    private val onClose: suspend () -> Unit = {},
) : FolderAccess {
    override suspend fun list(
        maxDepth: Int,
        maxEntries: Int,
    ): FolderListing {
        if (fileSystem.metadataOrNull(root)?.isDirectory != true) {
            throw FolderAccessException(
                FolderAccessError.NotFound,
                "The folder could not be found. It may have moved, or its drive is disconnected.",
            )
        }
        val entries = ArrayList<FolderEntry>()
        val incomplete = LinkedHashSet<String>()
        val queue = ArrayDeque<Pair<Path, String>>()
        queue.add(root to "")
        while (queue.isNotEmpty()) {
            val (directory, relative) = queue.removeFirst()
            val children =
                try {
                    fileSystem.list(directory)
                } catch (failure: IOException) {
                    if (relative.isEmpty()) {
                        throw FolderAccessException(
                            FolderAccessError.Io,
                            failure.message ?: "The folder could not be listed.",
                        )
                    }
                    incomplete += relative
                    continue
                }
            for (child in children) {
                val name = child.name
                if (name.isEmpty() || name.startsWith(".")) continue
                val childRelative = if (relative.isEmpty()) name else "$relative/$name"
                val metadata =
                    try {
                        fileSystem.metadataOrNull(child)
                    } catch (_: IOException) {
                        null
                    }
                if (metadata == null) {
                    incomplete += childRelative
                    continue
                }
                if (metadata.symlinkTarget != null) continue
                val isDirectory = metadata.isDirectory
                if (!isDirectory && !metadata.isRegularFile) continue
                entries +=
                    FolderEntry(
                        childRelative,
                        if (isDirectory) 0L else metadata.size ?: 0L,
                        metadata.lastModifiedAtMillis ?: 0L,
                        isDirectory,
                        child.toString(),
                    )
                if (isDirectory && childRelative.split('/').size <= maxDepth) queue.add(child to childRelative)
                if (entries.size >= maxEntries) return FolderListing(entries, incomplete, truncated = true)
            }
        }
        return FolderListing(entries, incomplete)
    }

    override suspend fun stage(entry: FolderEntry): StagedFile {
        val ref = entry.ref ?: throw FolderAccessException(FolderAccessError.Io, "The file could not be read from the folder.")
        return StagedFile(ref.toPath())
    }

    override suspend fun close(): Unit = onClose()
}
