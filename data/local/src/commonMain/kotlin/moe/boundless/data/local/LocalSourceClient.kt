package moe.boundless.data.local

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Breadcrumbs
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.NoErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ChapterDates
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.SourceFeed
import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.SourceSearchPage
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.data.sources.runtime.SourceClient
import okio.FileSystem
import okio.IOException
import okio.Path

/**
 * The client of Local Files: the imported titles read straight from the database and the files below the local files folder, so the
 * series page and the readers treat an imported title like one from any source. It keeps nothing in memory (every call reads fresh,
 * so there is nothing to invalidate). Browsing and searching it make no sense, and a screen never asks: Local Files is opened from its
 * own page.
 */
internal class LocalSourceClient(
    private val library: LocalLibrary,
    private val files: LocalFiles,
    private val fileSystem: FileSystem,
    private val pdf: PdfRasterizer?,
    private val errorLog: ErrorLog = NoErrorLog,
) : SourceClient {
    override val sourceId: String = LOCAL_SOURCE_ID

    override val feeds: List<SourceFeed> = emptyList()

    override suspend fun search(query: SourceSearchQuery): Outcome<SourceSearchPage> = Outcome.Success(SourceSearchPage(emptyList(), null))

    override suspend fun similarTo(
        manga: SourceManga,
        feed: String,
        limit: Int,
    ): Outcome<List<SourceManga>> = Outcome.Success(emptyList())

    override suspend fun details(mangaId: String): Outcome<SourceManga> {
        val series = library.series(mangaId) ?: return gone("This imported title no longer exists.")
        val cover = series.coverFile?.let { files.coverFile(series.id, it) }?.takeIf { fileSystem.exists(it) }
        return Outcome.Success(
            SourceManga(
                mangaId = series.id,
                title = series.title,
                image = cover?.let(LocalFiles::fileUrl),
                headers = null,
                summary = series.summary,
                tags = emptyList(),
                chapterCount = library.chapters(series.id).size,
                completed = true,
                publisher = series.author,
                status = null,
                contentRating = null,
                medium = if (series.medium == LocalMedium.Novel) SourceMedium.Novel else SourceMedium.Comics,
                author = series.author,
                communityRating = null,
                volumesId = null,
            ),
        )
    }

    override suspend fun chapters(mangaId: String): Outcome<List<SourceChapter>> {
        if (library.series(mangaId) == null) return gone("This imported title no longer exists.")
        return Outcome.Success(
            library.chapters(mangaId).map {
                SourceChapter(
                    id = it.id,
                    name = it.title,
                    number = it.number,
                    timeEpochMillis = it.createdAtEpochMillis,
                    scanlator = null,
                    volume = null,
                )
            },
        )
    }

    override suspend fun chapterDates(mangaId: String): Outcome<ChapterDates?> = Outcome.Success(null)

    override suspend fun chapterPages(
        mangaId: String,
        chapterId: String,
        bypassCache: Boolean,
    ): Outcome<ChapterContent> {
        val chapter = library.chapter(mangaId, chapterId) ?: return gone("This chapter no longer exists.")
        val dir = files.chapterDir(mangaId, chapterId)
        Breadcrumbs.note(
            "Open local chapter: ${chapter.title} (${chapter.format}, ${chapter.pageCount ?: 0} pages, ${chapter.byteSize / (1024 * 1024)} MB)",
        )
        if (chapter.isProse) {
            val body = dir / DefaultLocalImporter.BODY_FILE
            val size = fileSystem.metadataOrNull(body)?.size ?: 0L
            // The whole text is held in memory to be laid out, so a body this large would end the app instead of opening.
            if (size > MAX_BODY_BYTES) {
                errorLog.record("A book was too large to open: ${chapter.title} (${size / BYTES_PER_MB} MB of text).", LogLevel.Warning)
                return Outcome.Failure(
                    AppError.Storage("This book has ${size / BYTES_PER_MB} MB of text, more than can be opened on this device."),
                )
            }
            val text =
                try {
                    if (fileSystem.exists(body)) fileSystem.read(body) { readUtf8() } else ""
                } catch (_: IOException) {
                    ""
                }
            return Outcome.Success(ChapterContent(pages = emptyList(), headers = null, text = text))
        }
        val paths =
            try {
                if (chapter.format == ImportedFormat.Pdf) {
                    renderPdf(mangaId, chapter, bypassCache)
                } else {
                    files.pageFiles(dir).map { LocalFiles.fileUrl(it) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // Whatever a file does to the reader, the chapter fails with a sentence and the Error Log has it; the app goes on.
                errorLog.record("A chapter could not be opened: ${chapter.title}: ${e.message ?: e}", LogLevel.Error)
                return Outcome.Failure(AppError.Storage("This chapter could not be opened: ${e.message ?: "the file could not be read"}."))
            }
        return Outcome.Success(ChapterContent(pages = paths, headers = null, text = null))
    }

    // A PDF chapter draws each page the first time the chapter is opened and keeps the picture, so the file on disk is the cache. A
    // page that fails to draw is left out, which the reader shows as a short chapter, not a crash.
    //
    // A large PDF (hundreds of megabytes, thousands of pages) used to be opened again for every page and drawn at full size, and could
    // fill the phone or the app's memory, or crash inside the platform's PDF library, which no catch can stop. So: a run of pages is
    // drawn from one open file, a big book is drawn smaller, drawing stops before the device is full, and a marker file is written while
    // pages are drawn. A marker still there at the next open means the app was killed in the middle of a page: that PDF is then
    // left alone (the pages already drawn stay) until the reader reloads the chapter.
    private suspend fun renderPdf(
        mangaId: String,
        chapter: ImportedChapter,
        retry: Boolean,
    ): List<String> {
        val rasterizer = pdf ?: return emptyList()
        val dir = files.chapterDir(mangaId, chapter.id)
        val source = dir / DefaultLocalImporter.PDF_SOURCE
        val count = chapter.pageCount ?: 0
        if (count == 0 || !fileSystem.exists(source)) return emptyList()
        val marker = dir / DRAWING_MARKER
        val unreadable = dir / UNREADABLE_MARKER
        if (retry) {
            deleteQuietly(unreadable)
            rasterizer.forgive(source)
        }
        if (fileSystem.exists(marker)) {
            writeQuietly(unreadable)
            deleteQuietly(marker)
            errorLog.record(
                "A PDF stopped the app while its pages were drawn (${chapter.title}, $count pages). The pages not drawn yet are left out.",
                LogLevel.Error,
            )
        }
        val missing = (1..count).filter { !fileSystem.exists(dir / LocalCovers.pageName(it)) }
        if (missing.isNotEmpty() && !fileSystem.exists(unreadable)) {
            writeQuietly(marker)
            try {
                drawPages(
                    rasterizer,
                    source,
                    dir,
                    missing,
                    if (count >
                        LARGE_PDF_PAGES
                    ) {
                        LARGE_PAGE_DIMENSION
                    } else {
                        PAGE_DIMENSION
                    },
                    chapter.title,
                )
            } finally {
                deleteQuietly(marker)
            }
        }
        return (1..count).map { dir / LocalCovers.pageName(it) }.filter { fileSystem.exists(it) }.map(LocalFiles::fileUrl)
    }

    private suspend fun drawPages(
        rasterizer: PdfRasterizer,
        source: Path,
        dir: Path,
        missing: List<Int>,
        dimension: Int,
        title: String,
    ) {
        var drawn = 0
        var failedInARow = 0
        var stoppedFor: String? = null
        for (run in runsOf(missing)) {
            // Looked at before a run as well as after each page: a platform draws a batch of pages before it hands any back.
            val room = rasterizer.freeBytes(source)
            if (room != null && room < MIN_FREE_BYTES) {
                stoppedFor = "there is not enough free storage on this device"
                break
            }
            rasterizer.renderPages(source, run.first, run.last, dimension) { number, jpeg ->
                currentCoroutineContext().ensureActive()
                val free = rasterizer.freeBytes(source)
                if (free != null && free < MIN_FREE_BYTES) {
                    stoppedFor = "there is not enough free storage on this device"
                    return@renderPages false
                }
                if (jpeg == null) {
                    failedInARow++
                    if (failedInARow >= MAX_FAILED_IN_A_ROW) {
                        stoppedFor = "$MAX_FAILED_IN_A_ROW pages in a row could not be drawn"
                        return@renderPages false
                    }
                    return@renderPages true
                }
                failedInARow = 0
                val target = dir / LocalCovers.pageName(number)
                val part = dir / (LocalCovers.pageName(number) + ".part")
                fileSystem.write(part) { write(jpeg) }
                fileSystem.atomicMove(part, target)
                drawn++
                true
            }
            if (stoppedFor != null) break
        }
        stoppedFor?.let {
            errorLog.record("The drawing of a PDF ($title) stopped after $drawn pages because $it.", LogLevel.Warning)
        }
    }

    // The pages as runs of neighbours, so one open file serves a run: 3,4,5,9 is 3..5 and 9..9.
    private fun runsOf(pages: List<Int>): List<IntRange> {
        val runs = ArrayList<IntRange>()
        var from = pages.first()
        var previous = from
        for (page in pages.drop(1)) {
            if (page != previous + 1) {
                runs += from..previous
                from = page
            }
            previous = page
        }
        runs += from..previous
        return runs
    }

    private fun writeQuietly(path: Path) {
        try {
            fileSystem.write(path) { writeUtf8("") }
        } catch (_: IOException) {
            // A folder that cannot be written has no room to draw in either.
        }
    }

    private fun deleteQuietly(path: Path) {
        try {
            fileSystem.delete(path)
        } catch (_: IOException) {
            // Already gone.
        }
    }

    private fun gone(message: String): Outcome.Failure = Outcome.Failure(AppError.NotFound(message))

    private companion object {
        const val PAGE_DIMENSION = 2400
        const val MAX_BODY_BYTES = 64L * 1024 * 1024
        const val BYTES_PER_MB = 1024L * 1024
        const val LARGE_PAGE_DIMENSION = 1600
        const val LARGE_PDF_PAGES = 300
        const val MIN_FREE_BYTES = 200L * 1024 * 1024
        const val MAX_FAILED_IN_A_ROW = 5
        const val DRAWING_MARKER = ".drawing"
        const val UNREADABLE_MARKER = ".unreadable"
    }
}
