package moe.boundless.core.model.downloads

import moe.boundless.core.model.ChapterRef

/**
 * The folder names of saved chapters (the Flutter `sanitizeSegment`, from the RN app's `fsPaths.ts`). A source supplies its ids, so a
 * segment is made safe for any file system: an id that is already safe and short stays readable, any other gets a hash suffix.
 */
public object DownloadPaths {
    private const val MAX_SEGMENT = 60
    private const val FNV_OFFSET = 0x811c9dc5L
    private const val FNV_PRIME = 0x01000193L
    private const val MASK = 0xFFFFFFFFL
    private const val HEX_WIDTH = 8
    private const val HEX_RADIX = 16

    /** A file system safe, collision resistant folder name for [raw]. */
    public fun sanitizeSegment(raw: String): String {
        val cleaned =
            raw
                .map {
                    if ((it.isLetterOrDigit() && it.code < ASCII_LIMIT) || it == '.' || it == '_' ||
                        it == '-'
                    ) {
                        it
                    } else {
                        '_'
                    }
                }.joinToString("")
        val shortened = cleaned.take(MAX_SEGMENT)
        // An id of only dots would name the folder itself or its parent, so a delete of it would take the whole title.
        val safeAsIs = shortened == raw && raw.isNotEmpty() && raw.length <= MAX_SEGMENT && raw.any { it != '.' }
        if (safeAsIs) return shortened
        return "${shortened.ifEmpty { "id" }}-${fnv1a(raw)}"
    }

    /** `source/title/chapter`, each segment sanitized, the path of a chapter below the downloads folder. */
    public fun relativeFolder(chapter: ChapterRef): String =
        listOf(chapter.series.sourceId, chapter.series.mangaId, chapter.chapterId).joinToString("/") { sanitizeSegment(it) }

    /** The file name of page [index] of a chapter. */
    public fun pageFileName(index: Int): String = "$index.img"

    private val downloadFileName = Regex("""(\d+\.img|chapter\.txt)(\.part|\.moving)?""")

    /**
     * Whether a file at [segments] below a downloads folder (source, title, chapter, file) is one the app wrote. The folder may be
     * one the reader chose, with their own files in it, and those are never moved or deleted.
     */
    public fun isDownloadFile(segments: List<String>): Boolean = segments.size == 4 && downloadFileName.matches(segments[3])

    /** The file name of the text of a novel chapter. */
    public const val TEXT_FILE_NAME: String = "chapter.txt"

    private fun fnv1a(value: String): String {
        var hash = FNV_OFFSET
        for (unit in value) {
            hash = hash xor unit.code.toLong()
            hash = (hash * FNV_PRIME) and MASK
        }
        return hash.toString(HEX_RADIX).padStart(HEX_WIDTH, '0')
    }

    private const val ASCII_LIMIT = 128
}
