package moe.boundless.desktop.ui.local

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.boundless.feature.settings.local.PickedPath
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID

/** The file kinds the importer reads, for the dialog that picks them. */
internal val IMPORT_EXTENSIONS: List<String> =
    listOf("cbz", "zip", "cbr", "epub", "mobi", "azw", "azw3", "prc", "pdf", "txt", "md", "jpg", "jpeg", "png", "webp", "gif")

/** What the reader chose or dropped, sorted into what the holder takes. */
internal sealed interface ImportPick {
    /** Files to copy into the scratch folder and import. */
    data class Files(
        val paths: List<Path>,
    ) : ImportPick

    /** A folder of chapters, read where it lies. */
    data class Folder(
        val path: Path,
    ) : ImportPick

    /** Nothing that can be imported. */
    data object None : ImportPick
}

/** The step between the file dialog (or a drop) and the state holder of the Local Files page. */
internal object LocalImports {
    /** A drop with files imports the files and leaves folders out; a drop of only folders imports the first as a folder of chapters. */
    fun sort(dropped: List<Path>): ImportPick {
        val folders = dropped.filter { Files.isDirectory(it) }
        val files = dropped.filter { Files.isRegularFile(it) }
        return when {
            files.isNotEmpty() -> ImportPick.Files(files)
            folders.isNotEmpty() -> ImportPick.Folder(folders.first())
            else -> ImportPick.None
        }
    }

    /**
     * Copies each of [files] under its own name into its own folder below [scratch], because the importer deletes what it is given when
     * it is done and must never be handed the reader's original. A file that cannot be copied is left out; the copies made before it stay.
     */
    suspend fun stage(
        files: List<Path>,
        scratch: Path,
    ): List<PickedPath> =
        withContext(Dispatchers.IO) {
            val staged = ArrayList<PickedPath>()
            for (file in files) {
                val folder = scratch.resolve(UUID.randomUUID().toString())
                val target = folder.resolve(file.fileName.toString())
                try {
                    Files.createDirectories(folder)
                    Files.copy(file, target)
                    staged += PickedPath(file.fileName.toString(), target.toString())
                } catch (e: IOException) {
                    runCatching { Files.deleteIfExists(target) }
                    runCatching { Files.deleteIfExists(folder) }
                }
            }
            staged
        }
}
