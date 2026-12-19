package moe.boundless.data.local.format

/** Where one chapter of a picture book starts among its pages. */
public data class EpubPictureChapter(
    val title: String,
    /** The index of the chapter's first page, from 0. */
    val firstPage: Int,
)

/** An EPUB made of pictures (manga, comics, picture books): its pages in reading order and where its chapters begin. */
public data class EpubPictureBook(
    val title: String?,
    val author: String?,
    val summary: String?,
    /** The path inside the archive of each page's picture, in reading order. */
    val pages: List<String>,
    /** The chapters in order, the first starting at page 0. Empty when the book has no contents worth splitting on: it is one chapter. */
    val chapters: List<EpubPictureChapter>,
)

/**
 * Turns the entries of a picture book's contents into chapters. A contents often lists the cover, the credits and an afterword
 * beside the real chapters, and some list every page (more than one entry for every [MIN_PAGES] pages is no contents of chapters). A
 * chapter under [MIN_PAGES] pages joins the one after it (the last one joins the one before), so those fall away and what stays reads
 * as chapters. Fewer than two chapters means the book is one.
 */
internal object EpubPictureChapters {
    const val MIN_PAGES = 3

    fun split(
        entries: List<EpubPictureChapter>,
        pageCount: Int,
    ): List<EpubPictureChapter> {
        // Two entries at one page name the chapter after the later one. Pages before the first entry belong to the first chapter.
        val byStart = LinkedHashMap<Int, String>()
        for (entry in entries.sortedBy { it.firstPage }) if (entry.firstPage in 0 until pageCount) byStart[entry.firstPage] = entry.title
        // A contents with an entry for nearly every page lists pages, not chapters.
        if (byStart.size * MIN_PAGES > pageCount) return emptyList()
        val parts = byStart.map { (start, title) -> EpubPictureChapter(title, start) }.toMutableList()
        if (parts.isEmpty()) return emptyList()
        parts[0] = parts[0].copy(firstPage = 0)

        fun length(index: Int) = (if (index < parts.lastIndex) parts[index + 1].firstPage else pageCount) - parts[index].firstPage

        var index = 0
        while (parts.size > 1 && index < parts.size) {
            if (length(index) >= MIN_PAGES) {
                index++
            } else if (index < parts.lastIndex) {
                parts[index + 1] = parts[index + 1].copy(firstPage = parts[index].firstPage)
                parts.removeAt(index)
            } else {
                parts.removeAt(index)
            }
        }
        if (parts.size < 2) return emptyList()
        return parts.mapIndexed { number, part -> part.copy(title = part.title.ifBlank { "Chapter ${number + 1}" }) }
    }
}
