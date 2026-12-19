package moe.boundless.data.local

import moe.boundless.data.local.format.Archive
import moe.boundless.data.local.format.ArchiveTooLargeException
import moe.boundless.data.local.format.UnsafeArchiveException
import moe.boundless.data.local.format.isSafeEntryName
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.openZip

/** A zip file on disk read entry by entry, so a large archive is never held in memory whole. */
internal class ZipArchive(
    private val fileSystem: FileSystem,
    zipPath: Path,
    minUnpackBytes: Long = MIN_UNPACK_BYTES,
) : Archive {
    private val zip: FileSystem = fileSystem.openZip(zipPath)

    // The most the whole archive may unpack to. Pages are already compressed, so a real archive unpacks to about its own size; one
    // that unpacks to many times it is a zip bomb or damaged, and it would fill the device before the copy failed.
    private val unpackLimit: Long = maxOf(minUnpackBytes, (fileSystem.metadataOrNull(zipPath)?.size ?: 0L) * MAX_UNPACK_RATIO)
    private val entries: List<Path> by lazy { zip.listRecursively(ROOT).filter { zip.metadataOrNull(it)?.isRegularFile == true }.toList() }

    override fun names(): List<String> = entries.map { it.toString().removePrefix("/") }

    /** One entry in memory, or null when it is missing, unreadable or larger than [MAX_ENTRY_BYTES] (a damaged or hostile archive). */
    override fun read(name: String): ByteArray? =
        try {
            zip.read("/$name".toPath()) { if (request(MAX_ENTRY_BYTES + 1)) null else readByteArray() }
        } catch (_: IOException) {
            null
        }

    /**
     * Writes every file of the archive below [destination], refusing the whole archive first if any entry names a place outside it.
     * Returns how many bytes were written. A directory entry is made as needed; nothing is written for a name that looks hidden
     * to the system (`__MACOSX`, a dot file), since those are metadata some archivers add beside the real pages.
     */
    fun extractTo(destination: Path): Long {
        val names = names()
        if (names.any { !isSafeEntryName(it) }) throw UnsafeArchiveException()
        fileSystem.createDirectories(destination)
        var written = 0L
        for (name in names) {
            val segments = name.split('/').filter { it.isNotEmpty() }
            if (segments.any { it.startsWith(".") || it == "__MACOSX" }) continue
            val target = segments.fold(destination) { path, segment -> path / segment }
            target.parent?.let { fileSystem.createDirectories(it) }
            fileSystem.write(target) {
                val sink = this
                written +=
                    zip.read("/$name".toPath()) {
                        var copied = 0L
                        while (true) {
                            val read = read(sink.buffer, CHUNK_BYTES)
                            if (read == -1L) break
                            copied += read
                            if (written + copied > unpackLimit) throw ArchiveTooLargeException()
                            sink.emitCompleteSegments()
                        }
                        copied
                    }
            }
        }
        return written
    }

    private companion object {
        val ROOT: Path = "/".toPath()
        const val MAX_ENTRY_BYTES = 128L * 1024 * 1024
        const val MAX_UNPACK_RATIO = 20L
        const val MIN_UNPACK_BYTES = 256L * 1024 * 1024
        const val CHUNK_BYTES = 64L * 1024
    }
}
