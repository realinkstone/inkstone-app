package moe.boundless.data.downloads

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.downloads.DownloadPaths
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath

/** [DownloadFiles] over an okio [FileSystem]. */
internal class OkioDownloadFiles(
    private val rootOf: () -> Path,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : DownloadFiles {
    constructor(root: Path, fileSystem: FileSystem = FileSystem.SYSTEM) : this({ root }, fileSystem)

    // Read each time, so a folder the reader just chose is used by the next page without restarting.
    override val root: Path get() = rootOf()

    override fun chapterDir(chapter: ChapterRef): Path = root / DownloadPaths.relativeFolder(chapter).toPath()

    override fun pageFile(
        chapter: ChapterRef,
        index: Int,
    ): Path = chapterDir(chapter) / DownloadPaths.pageFileName(index)

    override fun partFile(
        chapter: ChapterRef,
        index: Int,
    ): Path = chapterDir(chapter) / (DownloadPaths.pageFileName(index) + PART_SUFFIX)

    override fun prepare(chapter: ChapterRef): Path = chapterDir(chapter).also { fileSystem.createDirectories(it) }

    override fun missingPages(
        chapter: ChapterRef,
        total: Int,
    ): List<Int> = (0 until total).filter { !hasPage(pageFile(chapter, it)) }

    override fun readPart(
        chapter: ChapterRef,
        index: Int,
    ): ByteArray = fileSystem.read(partFile(chapter, index)) { readByteArray() }

    override fun writePart(
        chapter: ChapterRef,
        index: Int,
        bytes: ByteArray,
    ) {
        fileSystem.write(partFile(chapter, index)) { write(bytes) }
    }

    override fun commit(
        chapter: ChapterRef,
        index: Int,
    ) {
        val part = partFile(chapter, index)
        // A server can answer 200 with an error page. Saved as a page it would never be fetched again, so it is refused here.
        val head =
            fileSystem.read(part) {
                request(HEAD_BYTES)
                buffer.snapshot().utf8()
            }
        if (looksLikeText(head)) {
            fileSystem.delete(part, mustExist = false)
            throw okio.IOException("The server sent a web page and not a picture")
        }
        fileSystem.atomicMove(part, pageFile(chapter, index))
    }

    private fun looksLikeText(head: String): Boolean {
        val start = head.trimStart()
        return start.startsWith("<!doctype", ignoreCase = true) || start.startsWith("<html", ignoreCase = true) || start.startsWith("{\"")
    }

    override fun byteSize(chapter: ChapterRef): Long = sizeOf(chapterDir(chapter))

    override fun pagePaths(
        chapter: ChapterRef,
        pageCount: Int,
    ): List<Path>? {
        if (pageCount <= 0) return null
        val paths = (0 until pageCount).map { pageFile(chapter, it) }
        return paths.takeIf { list -> list.all { hasPage(it) } }
    }

    override fun writeText(
        chapter: ChapterRef,
        text: String,
    ) {
        val file = chapterDir(chapter) / DownloadPaths.TEXT_FILE_NAME
        val part = chapterDir(chapter) / (DownloadPaths.TEXT_FILE_NAME + PART_SUFFIX)
        fileSystem.createDirectories(chapterDir(chapter))
        fileSystem.write(part) { writeUtf8(text) }
        fileSystem.atomicMove(part, file)
    }

    override fun readText(chapter: ChapterRef): String? {
        val file = chapterDir(chapter) / DownloadPaths.TEXT_FILE_NAME
        if (!hasPage(file)) return null
        return fileSystem.read(file) { readUtf8() }
    }

    override fun deleteChapter(chapter: ChapterRef) = deleteChapterFiles(chapterDir(chapter))

    // The folder may be one the reader chose with their own files in it: only the files the app wrote go, and the folders left empty.
    override fun deleteAll() {
        for (source in directories(root)) {
            for (title in directories(source)) {
                for (chapter in directories(title)) deleteChapterFiles(chapter)
                deleteIfEmpty(title)
            }
            deleteIfEmpty(source)
        }
    }

    private fun deleteChapterFiles(chapter: Path) {
        try {
            if (!fileSystem.exists(chapter)) return
            for (file in fileSystem.list(chapter)) {
                if (fileSystem.metadataOrNull(file)?.isRegularFile == true &&
                    isDownloadFile(file)
                ) {
                    fileSystem.delete(file, mustExist = false)
                }
            }
        } catch (e: IOException) {
            // Already gone, or in use: the next sweep takes what is left.
        }
        deleteIfEmpty(chapter)
    }

    private fun isDownloadFile(file: Path): Boolean = DownloadPaths.isDownloadFile(file.relativeTo(root).segments)

    private fun deleteIfEmpty(folder: Path) {
        if (isEmpty(folder)) deleteQuietly(folder)
    }

    override fun sweepOrphans(keep: Set<String>): OrphanSweep {
        if (!fileSystem.exists(root)) return OrphanSweep(0, 0L)
        var folders = 0
        var bytes = 0L
        for (source in directories(root)) {
            for (title in directories(source)) {
                for (chapter in directories(title)) {
                    val relative = "${source.name}/${title.name}/${chapter.name}"
                    if (relative in keep) continue
                    bytes += sizeOf(chapter)
                    deleteChapterFiles(chapter)
                    folders++
                }
                deleteIfEmpty(title)
            }
            deleteIfEmpty(source)
        }
        return OrphanSweep(folders, bytes)
    }

    private fun hasPage(path: Path): Boolean = (fileSystem.metadataOrNull(path)?.size ?: 0L) > 0L

    private fun sizeOf(folder: Path): Long =
        try {
            if (!fileSystem.exists(folder)) {
                0L
            } else {
                fileSystem.list(folder).filter { !it.name.endsWith(PART_SUFFIX) && isDownloadFile(it) }.sumOf {
                    fileSystem.metadataOrNull(it)?.takeIf { meta -> meta.isRegularFile }?.size
                        ?: 0L
                }
            }
        } catch (e: IOException) {
            0L
        }

    private fun directories(folder: Path): List<Path> =
        try {
            fileSystem.list(folder).filter { fileSystem.metadataOrNull(it)?.isDirectory == true }
        } catch (e: IOException) {
            emptyList()
        }

    private fun isEmpty(folder: Path): Boolean =
        try {
            fileSystem.list(folder).isEmpty()
        } catch (e: IOException) {
            false
        }

    private fun deleteQuietly(path: Path) {
        try {
            fileSystem.deleteRecursively(path, mustExist = false)
        } catch (e: IOException) {
            // Already gone, or never created. Nothing to clean up.
        }
    }

    private companion object {
        const val PART_SUFFIX = ".part"
        const val HEAD_BYTES = 64L
    }
}
