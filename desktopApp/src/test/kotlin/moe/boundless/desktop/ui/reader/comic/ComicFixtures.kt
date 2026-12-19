package moe.boundless.desktop.ui.reader.comic

import moe.boundless.core.images.ImageRef
import moe.boundless.feature.reader.ComicBook
import moe.boundless.feature.reader.ComicChapter
import moe.boundless.feature.reader.ReaderLanding

/** Chapters and books for the tests of the rows and the layouts. */
internal object ComicFixtures {
    fun chapter(
        id: String,
        pages: Int,
        label: String = "Chapter $id",
        endsSeries: Boolean = false,
        nextLabel: String? = "Chapter next",
    ): ComicChapter =
        ComicChapter(
            chapterId = id,
            label = label,
            number = 1.0,
            pages = List(pages) { ImageRef("https://example.com/$id/$it.jpg") },
            endsSeries = endsSeries,
            nextLabel = nextLabel,
        )

    fun book(
        vararg chapters: ComicChapter,
        landing: ReaderLanding? = null,
    ): ComicBook = ComicBook(chapters.toList(), landing)
}
