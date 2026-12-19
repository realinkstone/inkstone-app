package moe.boundless.data.downloads

import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import okio.Path

/** The pages of a completed download, in reading order. */
public data class SavedPages(
    val paths: List<Path>,
    /** The files are the source's obfuscated bytes and are put back in order when they are drawn. */
    val scrambled: Boolean,
)

/** What the reader asks before it asks a source: the files of a completed download. */
public interface DownloadedChapters {
    /** The saved pages of [chapter], or null when it has no completed download or a file is missing. Never throws. */
    public suspend fun pagesOf(chapter: ChapterRef): SavedPages?

    /** The saved text of a novel [chapter], or null when it has no completed text download. Never throws. */
    public suspend fun textOf(chapter: ChapterRef): String? = null

    /** What the device holds of [series] when the source cannot be asked: its title and its completed chapters. Null when none. */
    public suspend fun savedTitle(series: SeriesRef): SavedTitle? = null
}

/** The title and chapter list rebuilt from the completed downloads of a series, for reading with no connection. */
public data class SavedTitle(
    val title: String,
    val chapters: List<SourceChapter>,
    /** The cover address the downloads kept, or null when none of them has one. */
    val coverUrl: String? = null,
)
