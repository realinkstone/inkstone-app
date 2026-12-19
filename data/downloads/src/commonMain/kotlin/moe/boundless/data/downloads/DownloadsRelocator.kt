package moe.boundless.data.downloads

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.downloads.DownloadPaths
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.buffer
import okio.use

/**
 * Moves every saved chapter from one downloads folder to another. Each file is copied beside its place and renamed into it, so a
 * failure leaves no half written page; the source is removed only after every file arrived, so a failure leaves the chapters where
 * they were. Blocking: call it on the io dispatcher.
 */
public class DownloadsRelocator(
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) {
    /** Moves [from] into [to], reporting the bytes done and the bytes in all. Success with the number of bytes moved. */
    public fun move(
        from: Path,
        to: Path,
        onProgress: (done: Long, total: Long) -> Unit = { _, _ -> },
    ): Outcome<Long> {
        val source = from.normalized()
        val target = to.normalized()
        if (source == target) return Outcome.Success(0L)
        if (isInside(target, source) || isInside(source, target)) {
            return Outcome.Failure(
                AppError.InvalidInput("Choose a folder that is not inside the current downloads folder, or the other way round."),
            )
        }
        if (!fileSystem.exists(source)) return Outcome.Success(0L)
        val written = mutableListOf<Path>()
        var partial: Path? = null
        return try {
            val ours =
                fileSystem
                    .listRecursively(source)
                    .filter {
                        fileSystem.metadataOrNull(it)?.isRegularFile == true && DownloadPaths.isDownloadFile(it.relativeTo(source).segments)
                    }.toList()
            val files = ours.filter { !unfinished(it) }
            val total = files.sumOf { fileSystem.metadataOrNull(it)?.size ?: 0L }
            fileSystem.createDirectories(target)
            var done = 0L
            for (file in files) {
                val destination = target / file.relativeTo(source)
                destination.parent?.let { fileSystem.createDirectories(it) }
                val copy = destination.parent!! / (destination.name + MOVING_SUFFIX)
                partial = copy
                fileSystem.source(file).buffer().use { input -> fileSystem.sink(copy).buffer().use { output -> output.writeAll(input) } }
                fileSystem.atomicMove(copy, destination)
                partial = null
                written += destination
                done += fileSystem.metadataOrNull(destination)?.size ?: 0L
                onProgress(done, total)
            }
            // Only the files that moved are removed, and the folders they leave empty: the old folder may hold the reader's own files.
            for (file in ours) fileSystem.delete(file, mustExist = false)
            pruneEmpty(source)
            Outcome.Success(done)
        } catch (e: IOException) {
            partial?.let { fileSystem.delete(it, mustExist = false) }
            written.forEach { fileSystem.delete(it, mustExist = false) }
            Outcome.Failure(AppError.Storage(e.message ?: "The downloads could not be moved."))
        }
    }

    // A page still being written, or a copy an earlier move left half done: neither is a page, so neither moves.
    private fun unfinished(file: Path): Boolean = file.name.endsWith(PART_SUFFIX) || file.name.endsWith(MOVING_SUFFIX)

    // The chapter, title and source folders left empty below [root]; [root] itself stays.
    private fun pruneEmpty(root: Path) {
        val folders = fileSystem.listRecursively(root).filter { fileSystem.metadataOrNull(it)?.isDirectory == true }.toList()
        for (folder in folders.sortedByDescending { it.segments.size }) {
            if (fileSystem.list(folder).isEmpty()) fileSystem.delete(folder, mustExist = false)
        }
    }

    private companion object {
        const val PART_SUFFIX = ".part"
        const val MOVING_SUFFIX = ".moving"
    }

    private fun isInside(
        child: Path,
        parent: Path,
    ): Boolean = child != parent && child.toString().startsWith(parent.toString().trimEnd('/') + "/")
}
