package moe.boundless.data.sources.runtime

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.BookFile
import moe.boundless.core.model.ChapterContent

/**
 * Turns the book file a source's chapter is (an EPUB, a MOBI or a PDF, see [BookFile]) into what the reader opens: the text of the
 * book as a novel chapter, or a PDF's pages drawn as pictures on this device. The parts that know the formats live in `data/local`,
 * which binds the implementation; a graph without one answers [None], and the chapter keeps the notice its source wrote.
 */
public interface BookResolver {
    /**
     * Downloads [book] and reads it. [sourceId], [mangaId] and [chapterId] name the chapter, so a book that was read before is not
     * downloaded again (a download address can expire, the chapter it belongs to does not). A failure says in a sentence why the
     * book could not be opened.
     */
    public suspend fun resolve(
        sourceId: String,
        mangaId: String,
        chapterId: String,
        book: BookFile,
    ): Outcome<ChapterContent>

    /** The resolver of a graph that has none: every book stays the notice its source wrote. */
    public companion object None : BookResolver {
        override suspend fun resolve(
            sourceId: String,
            mangaId: String,
            chapterId: String,
            book: BookFile,
        ): Outcome<ChapterContent> = Outcome.Failure(AppError.InvalidInput("This app cannot open book files from a source yet."))
    }
}
