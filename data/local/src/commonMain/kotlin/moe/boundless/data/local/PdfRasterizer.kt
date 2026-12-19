package moe.boundless.data.local

import okio.Path

/**
 * What a platform can do with a PDF, which no shared code can: count its pages and draw one as a picture. A PDF chapter keeps the
 * original beside its pages and draws each page the first time the chapter is opened, so importing a large PDF is quick.
 */
public interface PdfRasterizer {
    /** The pages of [file], or null when it cannot be opened (damaged, or protected by a password). */
    public suspend fun pageCount(file: Path): Int?

    /** Page [pageNumber] (from 1) of [file] as a JPEG no larger than [maxDimension] on its longest side, or null when it fails. */
    public suspend fun renderPage(
        file: Path,
        pageNumber: Int,
        maxDimension: Int,
    ): ByteArray?

    /**
     * Draws pages [first] to [last] of [file] in order and gives each result to [accept] (null for a page that failed); [accept] answers
     * false to stop. A platform that has to open the file for every page (a large PDF is parsed again each time) overrides this to open
     * it once for a run of pages; the default draws one page at a time.
     */
    public suspend fun renderPages(
        file: Path,
        first: Int,
        last: Int,
        maxDimension: Int,
        accept: suspend (page: Int, jpeg: ByteArray?) -> Boolean,
    ) {
        for (number in first..last) {
            if (!accept(number, renderPage(file, number, maxDimension))) return
        }
    }

    /** The bytes still free where [file] lives, or null when the platform cannot say. Drawing stops before the device is full. */
    public fun freeBytes(file: Path): Long? = null

    /** The reader asked for [file] to be tried again: forget that it ever stopped the app. */
    public suspend fun forgive(file: Path) {}
}
