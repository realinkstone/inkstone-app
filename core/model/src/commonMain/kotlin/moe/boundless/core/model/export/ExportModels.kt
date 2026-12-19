package moe.boundless.core.model.export

import moe.boundless.core.model.downloads.ComicExportFormat
import moe.boundless.core.model.downloads.NovelExportFormat

/** Title level metadata for an export; every optional field is only set when known. */
public data class ExportMetadata(
    val title: String,
    val identifier: String,
    val language: String,
    val summary: String? = null,
    val author: String? = null,
    val genres: List<String> = emptyList(),
    val rightToLeft: Boolean = false,
)

/** One chapter: image paths in reading order, or a UTF-8 text file. Paths are file system paths as text. */
public data class ExportChapter(
    val label: String,
    val pagePaths: List<String> = emptyList(),
    val textPath: String? = null,
    /** The chapter's number when the source gave one, for the name of its own file. */
    val number: Double? = null,
)

/** Everything the writer needs, as plain data. [comicFormat] null means a novel built from [ExportChapter.textPath] as [novelFormat]. */
public data class ExportJob(
    val outputDir: String,
    val metadata: ExportMetadata,
    val chapters: List<ExportChapter>,
    val comicFormat: ComicExportFormat? = null,
    val includeComicInfo: Boolean = true,
    val coverPath: String? = null,
    /** The file a novel becomes, when [comicFormat] is null. */
    val novelFormat: NovelExportFormat = NovelExportFormat.Epub,
    /** Writes each chapter as a file of its own, named with the title and the chapter number, in any format. */
    val filePerChapter: Boolean = false,
    /** The file name without its extension, instead of the title's. Set for the files of a [filePerChapter] job. */
    val fileBase: String? = null,
) {
    val isNovel: Boolean get() = comicFormat == null
}

/** Where an export is: loading the text of a novel, setting its pages (a PDF book is laid out before it is drawn), or writing files. */
public enum class ExportStage {
    Loading,
    Preparing,
    Writing,
}

/** How far an export has got, for the bar. */
public data class ExportProgress(
    val stage: ExportStage,
    val done: Int,
    val total: Int,
    val fraction: Double,
)

/** The export failed for a reason the reader can read; [message] is safe to show as written. */
public class ExportException(
    message: String,
) : RuntimeException(message)
