package moe.boundless.desktop.platform

import moe.boundless.data.local.folders.FolderAccess
import moe.boundless.data.local.folders.FolderBackend
import moe.boundless.data.local.folders.FolderGrant
import moe.boundless.data.local.folders.FolderKind
import moe.boundless.data.local.folders.PathFolderAccess
import moe.boundless.data.local.folders.WatchedFolder
import okio.FileSystem
import okio.Path.Companion.toPath
import java.nio.file.Path

/**
 * Library folders on Windows are plain paths: the app is allowed to read any folder the reader can, so there is no grant to keep or to
 * lose. A folder that moved or whose drive is gone is reported by the listing as missing.
 */
internal class DesktopFolderBackend(
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : FolderBackend {
    override suspend fun open(folder: WatchedFolder): FolderAccess = PathFolderAccess(fileSystem, folder.uri.toPath())

    override suspend fun forget(folder: WatchedFolder) = Unit

    companion object {
        /** The grant for a folder the reader chose: its name, its path, and the canonical path as the identity two picks share. */
        fun grantOf(folder: Path): FolderGrant {
            val file = folder.toFile()
            val canonical = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
            return FolderGrant(
                name = file.name.ifEmpty { canonical },
                kind = FolderKind.Path,
                uri = canonical,
                bookmark = null,
                identityKey = if (HostOs.current == HostOs.Windows) canonical.lowercase() else canonical,
                displayPath = canonical,
            )
        }
    }
}
