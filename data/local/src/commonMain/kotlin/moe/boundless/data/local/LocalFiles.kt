package moe.boundless.data.local

import moe.boundless.core.model.downloads.DownloadPaths
import moe.boundless.core.model.text.NaturalSort
import moe.boundless.data.local.format.FormatDetection
import okio.FileSystem
import okio.IOException
import okio.Path

/** Where imported files live: the platform binds one below its documents folder. */
public data class LocalFilesRoot(
    val path: Path,
)

/**
 * The files of imported titles, laid out the way the downloads are:
 *
 * ```
 * <root>/<series>/cover.<ext>
 * <root>/<series>/<chapter>/<pages or body.txt or the extracted archive>
 * ```
 *
 * Ids are made safe for any file system the same way. No list of pages is stored: the picture files that are in a chapter's folder
 * are its pages, read fresh each time, so the page count of an import always matches what the reader opens.
 */
public class LocalFiles(
    public val root: Path,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) {
    public fun seriesDir(seriesId: String): Path = root / DownloadPaths.sanitizeSegment(seriesId)

    public fun chapterDir(
        seriesId: String,
        chapterId: String,
    ): Path = seriesDir(seriesId) / DownloadPaths.sanitizeSegment(chapterId)

    /** The cover of a title as it is stored: [fileName] inside its folder. */
    public fun coverFile(
        seriesId: String,
        fileName: String,
    ): Path = seriesDir(seriesId) / fileName

    /** Makes the folder for a chapter, and any folder above it. */
    public fun prepareChapter(
        seriesId: String,
        chapterId: String,
    ): Path = chapterDir(seriesId, chapterId).also { fileSystem.createDirectories(it) }

    /**
     * The page pictures in [chapterDir], in reading order. Folders inside count (a comic archive often keeps its pages in one),
     * and pages sort by their path inside the chapter, which keeps each folder's pages together. Only picture files are pages, which
     * is what leaves out `body.txt`, `ComicInfo.xml`, an original kept beside its pages, and the cruft some systems add (`.DS_Store`,
     * `Thumbs.db`, `__MACOSX`).
     */
    public fun pageFiles(chapterDir: Path): List<Path> {
        val pages = LinkedHashMap<String, Path>()
        for ((relative, file) in filesIn(chapterDir)) if (FormatDetection.hasImageExtension(relative)) pages[relative] = file
        return NaturalSort.sorted(pages.keys.toList()).map { pages.getValue(it) }
    }

    /** The `ComicInfo.xml` of a chapter wherever its archive put it, the shallowest winning. */
    public fun comicInfoFile(chapterDir: Path): Path? =
        filesIn(chapterDir)
            .filter { (relative, _) -> relative.substringAfterLast('/') == "ComicInfo.xml" }
            .minByOrNull { (relative, _) -> relative.count { it == '/' } }
            ?.second

    /** Every file below [dir] with its `/` separated path inside it, hidden files and `__MACOSX` skipped. */
    public fun filesIn(dir: Path): List<Pair<String, Path>> {
        if (!fileSystem.exists(dir)) return emptyList()
        val found = ArrayList<Pair<String, Path>>()
        try {
            for (path in fileSystem.listRecursively(dir)) {
                val metadata = fileSystem.metadataOrNull(path)
                if (metadata?.isRegularFile != true) continue
                val relative = path.relativeTo(dir).segments
                if (relative.any { it.startsWith(".") || it == "__MACOSX" }) continue
                found += relative.joinToString("/") to path
            }
        } catch (_: IOException) {
            // A folder that cannot be read has no files to offer.
        }
        return found
    }

    /** The bytes the files below [dir] take. */
    public fun sizeOf(dir: Path): Long = filesIn(dir).sumOf { (_, path) -> fileSystem.metadataOrNull(path)?.size ?: 0L }

    public fun deleteSeries(seriesId: String) {
        deleteQuietly(seriesDir(seriesId))
    }

    public fun deleteChapter(
        seriesId: String,
        chapterId: String,
    ) {
        deleteQuietly(chapterDir(seriesId, chapterId))
    }

    public fun deleteAll() {
        deleteQuietly(root)
    }

    private fun deleteQuietly(path: Path) {
        try {
            fileSystem.deleteRecursively(path, mustExist = false)
        } catch (_: IOException) {
            // Already gone, or never made.
        }
    }

    public companion object {
        /** The `file://` address of [path] as the image loaders take it: the scheme and then the absolute path, never URL encoded. */
        public fun fileUrl(path: Path): String = "file://$path"
    }
}
