package moe.boundless.feature.downloads.export

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.getOrNull
import moe.boundless.core.images.ImageRef
import moe.boundless.core.images.ImageRequestResolver
import moe.boundless.core.model.ChapterRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.downloads.ComicExportFormat
import moe.boundless.core.model.downloads.DownloadRecord
import moe.boundless.core.model.downloads.ExportDirection
import moe.boundless.core.model.downloads.ExportOrder
import moe.boundless.core.model.downloads.NovelExportFormat
import moe.boundless.core.model.export.ExportChapter
import moe.boundless.core.model.export.ExportException
import moe.boundless.core.model.export.ExportJob
import moe.boundless.core.model.export.ExportMetadata
import moe.boundless.core.model.export.ExportNames
import moe.boundless.core.model.export.ExportProgress
import moe.boundless.core.model.export.ExportStage
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.preferences.CustomCovers
import moe.boundless.core.preferences.reader.ReaderPreferences
import moe.boundless.data.downloads.DownloadStore
import moe.boundless.data.downloads.DownloadedChapters
import moe.boundless.data.downloads.PageFetch
import moe.boundless.data.downloads.PageFetcher
import moe.boundless.data.downloads.export.ExportReport
import moe.boundless.data.downloads.export.ExportWriter
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.sources.runtime.SourceClient
import moe.boundless.data.sources.runtime.SourceRuntime
import moe.boundless.data.sources.state.InstalledSourceRepository
import okio.FileSystem
import okio.IOException
import okio.Path
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

/** The files of a finished export, waiting in their own temporary folder to be shared. */
internal class ExportResult(
    val workDir: Path,
    val files: List<Path>,
    /** Sentences about what the files could not have, such as pages that could not be read. Empty when all went in. */
    val notices: List<String> = emptyList(),
)

/** A novel's chapters in reading order, and the name each goes by, which counts from the first chapter however the source lists them. */
internal class NovelListing(
    val chapters: List<SourceChapter>,
    val labels: Map<String, String>,
) {
    fun ordered(order: ExportOrder): List<SourceChapter> = ExportNames.arranged(chapters, order, chapters) { it.id }
}

/** The completed downloads of a title in reading order, and the source's chapter list when it answered (null offline). */
internal class DownloadListing(
    val readingOrder: List<DownloadRecord>,
    val source: List<SourceChapter>?,
) {
    /** Whether the source did not answer, so the release and source orders cannot be told and reading order stands. */
    val sourceMissing: Boolean get() = source.isNullOrEmpty()

    fun ordered(order: ExportOrder): List<DownloadRecord> = ExportNames.arranged(readingOrder, order, source) { it.chapter.chapterId }
}

/** The details a title came with and the metadata made from them. */
private class Gathered(
    val metadata: ExportMetadata,
    val details: SourceManga?,
)

/**
 * Builds the files of an export: it collects the pages or the text, the title's details and its cover, and hands them to the writer
 * (the Flutter `ExportService`). Every export lives in its own folder below [tempRoot], where only folders over an hour old are cleared, and is
 * deleted by [discard] once it has been shared.
 */
internal class ExportService(
    private val store: DownloadStore,
    private val downloaded: DownloadedChapters,
    private val runtime: SourceRuntime,
    private val installed: InstalledSourceRepository,
    private val library: LibraryRepository,
    private val customCovers: CustomCovers,
    private val readerPreferences: ReaderPreferences,
    private val resolver: ImageRequestResolver,
    private val fetcher: PageFetcher,
    private val writer: ExportWriter,
    private val errorLog: ErrorLog,
    private val dispatchers: DispatcherProvider,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val tempRoot: Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless_export",
    /** The folders a local cover may come from, besides the custom covers. Empty refuses every local cover. */
    private val localCoverRoots: suspend () -> List<Path> = { emptyList() },
    private val nowMillis: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val workDirs = ExportWorkDirs(fileSystem, tempRoot, nowMillis)
    private val localCovers =
        LocalCoverPolicy(fileSystem) {
            val own =
                runCatching {
                    customCovers.covers
                        .first()
                        .values
                        .mapNotNull { localPathOf(it)?.parent }
                }.getOrDefault(emptyList())
            localCoverRoots() + own
        }

    /**
     * The completed downloads of [series], first chapter first. A download keeps a label and no number, so a title whose labels carry
     * none (named chapters) used to fall to text order; the source's chapter list, when it answers, gives the order. Offline, the
     * numbers in the labels do.
     */
    suspend fun downloadedChapters(series: SeriesRef): DownloadListing {
        val records = store.completed().filter { it.chapter.series == series }
        val listed = sourceChapters(series)
        val ordered =
            if (listed.isNullOrEmpty()) {
                ExportNames.sortInReadingOrder(records, labelOf = { it.chapterLabel })
            } else {
                ExportNames.sortByChapterList(records, idOf = { it.chapter.chapterId }, labelOf = { it.chapterLabel }, source = listed)
            }
        return DownloadListing(ordered, listed)
    }

    // The source's chapter list, or null when it is offline, slow or failing: the order then comes from the labels.
    private suspend fun sourceChapters(series: SeriesRef): List<SourceChapter>? =
        try {
            withTimeoutOrNull(LIST_TIMEOUT) {
                runtime
                    .clientFor(series.sourceId)
                    .getOrNull()
                    ?.chapters(series.mangaId)
                    ?.getOrNull()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            null
        }

    /**
     * A novel's chapters first chapter first, the way the reader orders them (a source may list the newest first), each with the name it
     * goes by: the source's own, or "Chapter N" counting from the first.
     */
    suspend fun novelChapters(series: SeriesRef): NovelListing {
        val client = clientFor(series.sourceId)
        val listed =
            when (val chapters = client.chapters(series.mangaId)) {
                is Outcome.Success -> chapters.value
                is Outcome.Failure -> throw ExportException(chapters.error.message)
            }
        val ordered = ExportNames.inReadingOrder(listed)
        return NovelListing(ordered, ordered.withIndex().associate { (i, chapter) -> chapter.id to chapter.labelAt(i) })
    }

    suspend fun exportComics(
        target: ExportTarget,
        records: List<DownloadRecord>,
        format: ComicExportFormat,
        includeComicInfo: Boolean,
        direction: ExportDirection,
        filePerChapter: Boolean = false,
        onProgress: (ExportProgress) -> Unit,
    ): ExportResult {
        val workDir = newWorkDir()
        try {
            val chapters =
                records.map { record ->
                    val saved = downloaded.pagesOf(record.chapter)
                    if (saved == null) throw ExportException("${record.chapterLabel} is missing files. Try Verify Downloads.")
                    if (saved.scrambled) {
                        throw ExportException(
                            "${record.chapterLabel} was saved before pages were kept in order. Download it again.",
                        )
                    }
                    ExportChapter(record.chapterLabel, pagePaths = saved.paths.map { it.toString() })
                }
            val gathered = gather(target.series, target.title, comics = true, client = null, direction = direction)
            // One file that holds the whole title carries its cover; a file per chapter or a plain zip has no place for one.
            val wantsCover = format == ComicExportFormat.Epub || format == ComicExportFormat.CbzSingle || format == ComicExportFormat.Pdf
            val cover = if (wantsCover) coverFile(workDir, target, gathered.details) else null
            return write(workDir, gathered.metadata, chapters, format, includeComicInfo, cover, onProgress, filePerChapter = filePerChapter)
        } catch (e: Throwable) {
            discard(workDir)
            throw e
        }
    }

    /**
     * Takes each chapter's text from its download or the source, writes it to disk, then builds the file the novel becomes: an EPUB, a
     * PDF, a web page or a text file. [chapters] are in reading order and [labels] name them.
     */
    suspend fun exportNovel(
        target: ExportTarget,
        chapters: List<SourceChapter>,
        labels: Map<String, String>,
        format: NovelExportFormat,
        direction: ExportDirection,
        filePerChapter: Boolean = false,
        onProgress: (ExportProgress) -> Unit,
    ): ExportResult {
        val workDir = newWorkDir()
        try {
            val client = clientFor(target.series.sourceId)
            val textDir = workDir / "text"
            withContext(dispatchers.io) { fileSystem.createDirectories(textDir) }
            val exportChapters = ArrayList<ExportChapter>(chapters.size)
            for ((i, chapter) in chapters.withIndex()) {
                onProgress(ExportProgress(ExportStage.Loading, i, chapters.size, i.toDouble() / chapters.size))
                val label = labels[chapter.id] ?: chapter.labelAt(i)
                val text =
                    downloaded.textOf(ChapterRef(target.series, chapter.id))
                        ?: chapterText(client, target.series.mangaId, chapter, label)
                val file = textDir / "$i.txt"
                withContext(dispatchers.io) { fileSystem.write(file) { writeUtf8(text) } }
                exportChapters += ExportChapter(label, textPath = file.toString(), number = chapter.number)
            }
            val gathered = gather(target.series, target.title, comics = false, client = client, direction = direction)
            val cover = coverFile(workDir, target, gathered.details)
            return write(
                workDir,
                gathered.metadata,
                exportChapters,
                null,
                includeComicInfo = false,
                cover = cover,
                onProgress = onProgress,
                novelFormat = format,
                filePerChapter = filePerChapter,
            )
        } catch (e: Throwable) {
            discard(workDir)
            throw e
        }
    }

    /** Deletes the folder of an export that was shared, cancelled or dismissed. */
    suspend fun discard(workDir: Path) {
        // A cancelled export still cleans up after itself.
        withContext(NonCancellable + dispatchers.io) { deleteQuietly(workDir) }
    }

    private suspend fun write(
        workDir: Path,
        metadata: ExportMetadata,
        chapters: List<ExportChapter>,
        format: ComicExportFormat?,
        includeComicInfo: Boolean,
        cover: String?,
        onProgress: (ExportProgress) -> Unit,
        novelFormat: NovelExportFormat = NovelExportFormat.Epub,
        filePerChapter: Boolean = false,
    ): ExportResult {
        val out = workDir / "out"
        val job = ExportJob(out.toString(), metadata, chapters, format, includeComicInfo, cover, novelFormat, filePerChapter)
        val report = ExportReport()
        val files =
            withContext(dispatchers.io) {
                writer.write(job, report) { done, fraction -> onProgress(ExportProgress(report.stage, done, chapters.size, fraction)) }
            }
        val notices = ArrayList<String>()
        if (report.skippedPages > 0) {
            val pages = if (report.skippedPages == 1) "1 page" else "${report.skippedPages} pages"
            notices += "$pages could not be read and ${if (report.skippedPages == 1) "was" else "were"} left out."
            errorLog.record("An export left out $pages that could not be read.", LogLevel.Warning)
        }
        notices += report.notes
        return ExportResult(workDir, files, notices)
    }

    private suspend fun clientFor(sourceId: String): SourceClient =
        when (val client = runtime.clientFor(sourceId)) {
            is Outcome.Success -> client.value
            is Outcome.Failure -> throw ExportException(client.error.message)
        }

    // One fresh retry for a flaky connection, as the Flutter export does.
    private suspend fun chapterText(
        client: SourceClient,
        mangaId: String,
        chapter: SourceChapter,
        label: String,
    ): String {
        suspend fun load(fresh: Boolean): Outcome<String> {
            val loaded = withTimeoutOrNull(CHAPTER_TIMEOUT) { client.chapterPages(mangaId, chapter.id, bypassCache = fresh) }
            return when (loaded) {
                null -> Outcome.Failure(AppError.Network("The chapter took too long to load."))
                is Outcome.Success -> Outcome.Success(loaded.value.text.orEmpty())
                is Outcome.Failure -> loaded
            }
        }
        val first = load(fresh = false)
        if (first is Outcome.Success) return first.value
        val second = load(fresh = true)
        if (second is Outcome.Success) return second.value
        val reason = (second as Outcome.Failure).error.message
        throw ExportException("Could not load $label: $reason")
    }

    private suspend fun gather(
        series: SeriesRef,
        title: String,
        comics: Boolean,
        client: SourceClient?,
        direction: ExportDirection,
    ): Gathered {
        val details =
            withTimeoutOrNull(DETAILS_TIMEOUT) {
                (client ?: runtime.clientFor(series.sourceId).getOrNull())?.details(series.mangaId)?.getOrNull()
            }
        val entry = library.get(series)
        val genres = details?.tags?.takeIf { it.isNotEmpty() } ?: entry?.genres.orEmpty()
        val language = languageOf(series.sourceId)
        val rightToLeft =
            when (direction) {
                ExportDirection.LeftToRight -> {
                    false
                }

                ExportDirection.RightToLeft -> {
                    true
                }

                // A comic goes the way the reader opens it; a novel the way its language is written.
                ExportDirection.Auto -> {
                    if (comics) {
                        readerPreferences.settings
                            .first()
                            .comicsFor(series.sourceId, series.mangaId)
                            .readingMode == ComicReadingMode.PagedRtl
                    } else {
                        ExportNames.isRightToLeftLanguage(language)
                    }
                }
            }
        val metadata =
            ExportMetadata(
                title = title,
                identifier = "urn:boundless:${ExportNames.percentEncode(series.sourceId)}:${ExportNames.percentEncode(series.mangaId)}",
                language = language,
                summary = details?.summary,
                author = details?.author,
                genres = genres,
                rightToLeft = rightToLeft,
            )
        return Gathered(metadata, details)
    }

    // The source's declared language when it is a language tag, else "und" (undetermined).
    private suspend fun languageOf(sourceId: String): String {
        val declared = installed.get(sourceId)?.language?.trim()
        return if (declared != null && LANGUAGE_TAG.matches(declared)) declared else UNDETERMINED
    }

    // Copies the cover into [workDir]: the one the reader picked for the title, else the source's own, else the library's, else the one
    // the sheet was opened with. A cover is optional, so any failure moves on to the next and the last is no cover.
    private suspend fun coverFile(
        workDir: Path,
        target: ExportTarget,
        details: SourceManga?,
    ): String? {
        val entry = library.get(target.series)
        val file = workDir / "cover"
        val picked = runCatching { customCovers.covers.first()["${target.series.sourceId}:${target.series.mangaId}"] }.getOrNull()
        val candidates =
            listOf(
                picked to null,
                details?.image to details?.headers,
                entry?.coverUrl to entry?.imageHeaders,
                target.coverUrl to null,
            ).filter { !it.first.isNullOrEmpty() }
        for ((url, headers) in candidates) {
            if (url == null) continue
            if (saveCover(url, headers, target, file)) return file.toString()
        }
        return null
    }

    private suspend fun saveCover(
        url: String,
        headers: Map<String, String>?,
        target: ExportTarget,
        file: Path,
    ): Boolean =
        try {
            withContext(dispatchers.io) { if (fileSystem.exists(file)) fileSystem.delete(file) }
            val local = localPathOf(url)
            if (local != null) {
                val real = withContext(dispatchers.io) { localCovers.allowed(local) }
                if (real == null) {
                    errorLog.record("An export did not use a cover outside the app's folders.", LogLevel.Warning)
                    return false
                }
                withContext(dispatchers.io) { fileSystem.copy(real, file) }
                withContext(dispatchers.io) { fileSystem.exists(file) && (fileSystem.metadataOrNull(file)?.size ?: 0L) > 0L }
            } else {
                val ref = ImageRef(url = url, sourceId = target.series.sourceId, headers = headers)
                val saved = fetcher.fetch(resolver.resolve(ref), file, COVER_TIMEOUT)
                saved is PageFetch.Saved && saved.bytes > 0L
            }
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            errorLog.record("The cover for an export could not be read: ${e.message}", LogLevel.Warning)
            false
        }

    private suspend fun newWorkDir(): Path = withContext(dispatchers.io) { workDirs.create() }

    private fun deleteQuietly(path: Path) {
        try {
            fileSystem.deleteRecursively(path, mustExist = false)
        } catch (_: IOException) {
            // Already gone.
        }
    }

    private companion object {
        val CHAPTER_TIMEOUT = 60.seconds
        val DETAILS_TIMEOUT = 15.seconds
        val LIST_TIMEOUT = 10.seconds
        val COVER_TIMEOUT = 20.seconds
        val LANGUAGE_TAG = Regex("""^[A-Za-z]{2,3}(-[A-Za-z0-9]{1,8})*$""")
        const val UNDETERMINED = "und"
    }
}
