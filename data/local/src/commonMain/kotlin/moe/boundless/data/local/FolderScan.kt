package moe.boundless.data.local

import moe.boundless.core.model.text.NaturalSort
import moe.boundless.data.local.format.FormatDetection
import okio.FileSystem
import okio.IOException
import okio.Path

/** One chapter a folder holds: a file to import as it is, or the pictures of one folder, which are the pages of a chapter. */
internal class ScannedItem(
    /** The `/` separated path of the file or folder below the scanned one, which gives the reading order. */
    val key: String,
    /** The name the chapter is listed under: the file's name, or the folder's. */
    val name: String,
    val file: Path?,
    val pictures: List<Path>,
)

internal class FolderScanResult(
    val items: List<ScannedItem>,
    /** A picture in the top folder that is named like a cover, kept for the title's cover. */
    val cover: Path?,
)

/**
 * Reads a folder the way a reader lays out a library on disk: every folder of pictures is a chapter, every book or archive file is a
 * chapter, and chapters run in natural order of their paths. Loose pictures beside chapters are not pages (they are a cover or
 * extras), and files of no format we read are passed over without a word, so a stray `.nfo` does not fill a report.
 */
internal object FolderScan {
    fun scan(
        fileSystem: FileSystem,
        root: Path,
        rootName: String,
    ): FolderScanResult {
        val byDir = LinkedHashMap<String, MutableList<Pair<String, Path>>>()
        try {
            for (path in fileSystem.listRecursively(root)) {
                if (fileSystem.metadataOrNull(path)?.isRegularFile != true) continue
                val segments = path.relativeTo(root).segments
                if (segments.any { it.startsWith(".") || it == "__MACOSX" }) continue
                val dir = segments.dropLast(1).joinToString("/")
                byDir.getOrPut(dir) { ArrayList() } += segments.last() to path
            }
        } catch (_: IOException) {
            // A folder that cannot be read has nothing to offer.
        }

        val books = byDir.mapValues { (_, files) -> files.filter { (name, _) -> isBook(name) } }
        val pictures = byDir.mapValues { (_, files) -> files.filter { (name, _) -> FormatDetection.hasImageExtension(name) } }
        val dirsWithChapters = books.filterValues { it.isNotEmpty() }.keys + pictures.filterValues { it.isNotEmpty() }.keys

        val items = ArrayList<ScannedItem>()
        for ((dir, found) in books) {
            for ((name, path) in found) items += ScannedItem(if (dir.isEmpty()) name else "$dir/$name", name, path, emptyList())
        }
        var cover: Path? = null
        for ((dir, found) in pictures) {
            if (found.isEmpty()) continue
            val beside =
                books.getValue(dir).isNotEmpty() || dirsWithChapters.any { it.startsWith(if (dir.isEmpty()) "" else "$dir/") && it != dir }
            if (beside) {
                if (dir.isEmpty()) cover = found.firstOrNull { (name, _) -> isCoverName(name) }?.second
                continue
            }
            val ordered = NaturalSort.sorted(found.map { it.first }).map { sorted -> found.first { it.first == sorted }.second }
            items += ScannedItem(dir, if (dir.isEmpty()) rootName else dir.substringAfterLast('/'), null, ordered)
        }
        val sorted = items.sortedWith { a, b -> NaturalSort.compare(a.key, b.key) }
        return FolderScanResult(sorted, cover)
    }

    private fun isBook(name: String): Boolean = name.lowercase().substringAfterLast('.', "") in FormatDetection.BOOK_EXTENSIONS

    private fun isCoverName(name: String): Boolean = name.substringBeforeLast('.').lowercase() in COVER_STEMS

    private val COVER_STEMS = setOf("cover", "folder", "poster", "front", "thumb")
}
