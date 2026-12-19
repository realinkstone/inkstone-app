package moe.boundless.desktop.ui.reader.comic

/**
 * Where a renderer starts when no landing says: the place the reader was at when this renderer was made. A reader that came back
 * from a page pushed over it, or that switched between the strip and the pager, stands where it stood. [page] is -1 for a strip,
 * which only knows its share.
 */
internal data class ResumePoint(
    val chapterId: String?,
    val page: Int,
    val fraction: Double,
)
