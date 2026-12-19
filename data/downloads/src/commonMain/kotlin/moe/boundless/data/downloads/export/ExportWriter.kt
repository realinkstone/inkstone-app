package moe.boundless.data.downloads.export

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.yield
import moe.boundless.core.model.downloads.ComicExportFormat
import moe.boundless.core.model.downloads.NovelExportFormat
import moe.boundless.core.model.export.ComicInfoPage
import moe.boundless.core.model.export.EpubItem
import moe.boundless.core.model.export.EpubNavEntry
import moe.boundless.core.model.export.ExportChapter
import moe.boundless.core.model.export.ExportException
import moe.boundless.core.model.export.ExportJob
import moe.boundless.core.model.export.ExportMarkup
import moe.boundless.core.model.export.ExportMetadata
import moe.boundless.core.model.export.ExportNames
import moe.boundless.core.model.export.ExportStage
import moe.boundless.core.model.export.ImageKind
import moe.boundless.core.model.export.NovelDocuments
import okio.ByteString.Companion.toByteString
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.use
import kotlin.time.Clock

/** What an export noticed on the way that the reader should hear of: pages that could not be read are left out, never silently. */
public class ExportReport {
    /** Where the export is now, for the words over the bar. */
    public var stage: ExportStage = ExportStage.Writing
        internal set

    /** Pages that could not be decoded and so are not in the file. */
    public var skippedPages: Int = 0
        internal set

    /** Things the file could not have, such as bookmarks, in a sentence each. */
    public val notes: MutableList<String> = ArrayList()
}

/** Called after every page and every chapter with the chapters done and the fraction of the pages written. */
public typealias ExportTick = suspend (chaptersDone: Int, fraction: Double) -> Unit

/**
 * Writes an export job to files in `job.outputDir` and returns them (the Flutter `export_writer.dart`, which made CBZ and EPUB; PDF,
 * a zip of pictures and a novel as HTML or text are new). Pictures are copied as they are; in an EPUB or a PDF a type the format
 * cannot take goes through the [EpubImageTranscoder]. A partial file is deleted on failure and on cancellation. Blocking file work:
 * call it on the io dispatcher.
 */
public class ExportWriter private constructor(
    private val fileSystem: FileSystem,
    private val transcoder: EpubImageTranscoder,
    private val clock: Clock,
    private val bookPlatform: BookPlatform,
    private val report: ExportReport,
    @Suppress("UNUSED_PARAMETER") perRun: Unit,
) {
    public constructor(
        fileSystem: FileSystem,
        transcoder: EpubImageTranscoder,
        clock: Clock,
        bookPlatform: BookPlatform = NoBookPlatform,
    ) : this(fileSystem, transcoder, clock, bookPlatform, ExportReport(), Unit)

    private val probe = ImageProbe(fileSystem)

    /** Each call runs on a copy of its own, so its report and scratch counter are never shared with an export running at the same time. */
    public suspend fun write(
        job: ExportJob,
        report: ExportReport = ExportReport(),
        tick: ExportTick,
    ): List<Path> = ExportWriter(fileSystem, transcoder, clock, bookPlatform, report, Unit).run(job, tick)

    private suspend fun run(
        job: ExportJob,
        tick: ExportTick,
    ): List<Path> {
        if (job.chapters.isEmpty()) throw ExportException("Nothing to export.")
        fileSystem.createDirectories(job.outputDir.toPath())
        return try {
            when {
                !job.filePerChapter -> {
                    writeAs(job, tick)
                }

                // A CBZ or a zip of pictures already has the per chapter writer, with its ComicInfo for each chapter.
                job.comicFormat == ComicExportFormat.ImageZip -> {
                    writeCbzPerChapter(job, tick, extension = "zip", withComicInfo = false)
                }

                job.comicFormat == ComicExportFormat.CbzSingle || job.comicFormat == ComicExportFormat.CbzPerChapter -> {
                    writeCbzPerChapter(job, tick)
                }

                else -> {
                    writeEach(job, tick)
                }
            }
        } catch (_: IOException) {
            throw ExportException("The export could not be written. Check the free space and try again.")
        } finally {
            fileSystem.deleteRecursively(scratchOf(job))
        }
    }

    private suspend fun writeAs(
        job: ExportJob,
        tick: ExportTick,
    ): List<Path> =
        when (job.comicFormat) {
            null -> {
                when (job.novelFormat) {
                    NovelExportFormat.Epub -> writeNovelEpub(job, tick)
                    NovelExportFormat.Pdf -> writeNovelPdf(job, tick)
                    NovelExportFormat.Html -> writeNovelHtml(job, tick)
                    NovelExportFormat.Text -> writeNovelText(job, tick)
                }
            }

            ComicExportFormat.CbzSingle -> {
                writeCbzSingle(job, tick)
            }

            ComicExportFormat.CbzPerChapter -> {
                writeCbzPerChapter(job, tick)
            }

            ComicExportFormat.Epub -> {
                writeComicEpub(job, tick)
            }

            ComicExportFormat.Pdf -> {
                writeComicPdf(job, tick)
            }

            ComicExportFormat.ImageZip -> {
                writeCbzSingle(job, tick, extension = "zip", withComicInfo = false)
            }
        }

    private fun baseName(job: ExportJob): String = job.fileBase ?: ExportNames.sanitizeFileName(job.metadata.title)

    /** The chapter number as it sits in a file name, padded so the names sort in reading order. */
    private fun numberNames(chapters: List<ExportChapter>): List<String> =
        ExportNames
            .fileNumbers(chapters.map { it.number ?: ExportNames.chapterNumberFromLabel(it.label) })
            .map { ExportNames.paddedNumber(it) }

    /**
     * One file for each chapter in any format: "Title - 0017.epub". Each file is a book of its own, titled with the chapter, and a
     * chapter that has nothing readable is left out with a note, so one bad chapter does not lose the rest.
     */
    private suspend fun writeEach(
        job: ExportJob,
        tick: ExportTick,
    ): List<Path> {
        val meta = job.metadata
        val titleBase = ExportNames.sanitizeFileName(meta.title, TITLE_NAME_LENGTH)
        val numbers = numberNames(job.chapters)
        val total = job.chapters.size
        val written = ArrayList<Path>()
        var failure: ExportException? = null
        try {
            for ((c, chapter) in job.chapters.withIndex()) {
                val one =
                    job.copy(
                        chapters = listOf(chapter),
                        filePerChapter = false,
                        fileBase = "$titleBase - ${numbers[c]}",
                        metadata =
                            meta.copy(
                                title = "${meta.title} - ${chapter.label}",
                                identifier = "${meta.identifier}:${pad(c + 1, 4)}",
                            ),
                    )
                try {
                    written += writeAs(one) { _, fraction -> tick(if (fraction >= 1.0) c + 1 else c, (c + fraction) / total) }
                } catch (e: ExportException) {
                    failure = failure ?: e
                    report.notes += "${chapter.label} could not be exported."
                }
                tick(c + 1, (c + 1).toDouble() / total)
            }
            if (written.isEmpty()) throw failure ?: ExportException("Nothing to export.")
            return written
        } catch (e: Throwable) {
            for (path in written) deleteQuietly(path)
            throw e
        }
    }

    private fun scratchOf(job: ExportJob): Path = job.outputDir.toPath() / SCRATCH

    // One zip being written: the file, its sink and the writer over them.
    private inner class Archive(
        val path: Path,
    ) {
        private val sink = fileSystem.sink(path).buffer()
        private val zip = ZipWriter(sink, clock.now().toEpochMilliseconds())
        private var closed = false

        fun text(
            name: String,
            content: String,
        ) = zip.addText(name, content)

        fun bytes(
            name: String,
            content: ByteArray,
        ) = zip.addBytes(name, content)

        fun file(
            name: String,
            source: Path,
        ) = zip.addFile(name, fileSystem, source)

        fun close() {
            closed = true
            try {
                zip.finish()
            } finally {
                sink.close()
            }
        }

        fun discard() {
            if (!closed) {
                closed = true
                try {
                    sink.close()
                } catch (_: IOException) {
                    // Already closed or never opened.
                }
            }
            deleteQuietly(path)
        }
    }

    private fun deleteQuietly(path: Path) {
        try {
            fileSystem.delete(path)
        } catch (_: IOException) {
            // Never written.
        }
    }

    private fun pad(
        value: Int,
        width: Int,
    ): String = value.toString().padStart(width, '0')

    private fun digits(count: Int): Int = maxOf(3, count.toString().length)

    private fun pageTotal(chapters: List<ExportChapter>): Int = chapters.sumOf { it.pagePaths.size }

    private fun fraction(
        done: Int,
        total: Int,
    ): Double = if (total == 0) 1.0 else done.toDouble() / total

    private suspend fun checkpoint() {
        currentCoroutineContext().ensureActive()
        yield()
    }

    private fun extensionOf(page: String): String = probe.kindOf(page.toPath()).extension

    // One archive with a folder for each chapter: a CBZ, or with another [extension] and no ComicInfo a plain zip of pictures.
    private suspend fun writeCbzSingle(
        job: ExportJob,
        tick: ExportTick,
        extension: String = "cbz",
        withComicInfo: Boolean = job.includeComicInfo,
    ): List<Path> {
        val meta = job.metadata
        val name = ExportNames.uniqueFileName(baseName(job), extension, mutableSetOf())
        val zip = Archive(job.outputDir.toPath() / name)
        try {
            val chapters = readableChapters(job.chapters)
            val totalPages = pageTotal(chapters)
            if (totalPages == 0) throw ExportException("None of these pages could be read.")
            // The cover, when the title has one that is a picture, goes first so a reader opens on it.
            val cover = job.coverPath?.takeIf { probe.kindOf(it.toPath()) != ImageKind.Unknown }
            val offset = if (cover != null) 1 else 0
            if (withComicInfo) {
                val pages = ArrayList<ComicInfoPage>()
                var at = offset
                if (cover != null) pages += ComicInfoPage(0, frontCover = true)
                for ((c, chapter) in chapters.withIndex()) {
                    if (chapter.pagePaths.isEmpty()) continue
                    pages += ComicInfoPage(at, frontCover = cover == null && c == 0, bookmark = chapter.label)
                    at += chapter.pagePaths.size
                }
                zip.text(
                    "ComicInfo.xml",
                    ExportMarkup.comicInfoXml(
                        series = meta.title,
                        pageCount = totalPages + offset,
                        summary = meta.summary,
                        writer = meta.author,
                        genres = meta.genres,
                        rightToLeft = meta.rightToLeft,
                        languageIso = meta.language,
                        year = ExportMarkup.utcFields(clock.now().toEpochMilliseconds()).year,
                        pages = pages,
                    ),
                )
            }
            // A CBZ is flat: every picture sits at the top, named so a reader that sorts by name (most do) gets reading order, and the
            // chapters are in ComicInfo. A zip of pictures keeps a folder for each chapter.
            val flat = extension == "cbz"
            val coverName = if (flat) "c0000_cover" else "000 Cover"
            if (cover != null) zip.file("$coverName.${extensionOf(cover)}", cover.toPath())
            val chapterDigits = digits(chapters.size)
            val pageDigits = digits(chapters.maxOf { it.pagePaths.size })
            var pagesDone = 0
            for ((c, chapter) in chapters.withIndex()) {
                val folder = "${pad(c + 1, chapterDigits)} ${ExportNames.sanitizeFileName(chapter.label, CHAPTER_NAME_LENGTH)}"
                var written = 0
                for (source in chapter.pagePaths) {
                    val stem =
                        if (flat) {
                            "c${pad(c + 1, CBZ_CHAPTER_DIGITS)}_p${pad(written + 1, pageDigits)}"
                        } else {
                            "$folder/${pad(written + 1, pageDigits)}"
                        }
                    if (addPage(zip, stem, source)) written++
                    pagesDone++
                    checkpoint()
                    tick(c, fraction(pagesDone, totalPages))
                }
                tick(c + 1, fraction(pagesDone, totalPages))
            }
            zip.close()
            return listOf(zip.path)
        } catch (e: Throwable) {
            zip.discard()
            throw e
        }
    }

    /** The first bytes of [path], or null when it cannot be read. */
    private fun headOf(path: Path): ByteArray? =
        try {
            fileSystem.read(path) { readByteArray(minOf(HEAD_BYTES.toLong(), fileSystem.metadata(path).size ?: 0L)) }
        } catch (_: IOException) {
            null
        }

    /** False for a missing, unreadable or empty file and for one that starts like text (HTML, XML, JSON); true for any other bytes. */
    private fun mayBePicture(head: ByteArray?): Boolean {
        if (head == null || head.isEmpty()) return false
        var i = 0
        if (head.size >= 3 && head[0] == 0xEF.toByte() && head[1] == 0xBB.toByte() && head[2] == 0xBF.toByte()) i = 3
        while (i < head.size && head[i].toInt().toChar().isWhitespace()) i++
        if (i >= head.size) return false
        val c = head[i].toInt().toChar()
        return c != '<' && c != '{' && c != '['
    }

    /** The extension a CBZ page gets: its known kind's, or for JXL and HEIC the one that names them, else `jpg` as before. */
    private fun cbzExtension(
        kind: ImageKind,
        head: ByteArray,
    ): String {
        if (kind != ImageKind.Unknown) return kind.extension

        fun at(
            offset: Int,
            text: String,
        ) = head.size >= offset + text.length && text.indices.all { head[offset + it] == text[it].code.toByte() }
        return when {
            head.size >= 2 && head[0] == 0xFF.toByte() && head[1] == 0x0A.toByte() -> "jxl"
            at(4, "JXL ") -> "jxl"
            at(4, "ftypheic") || at(4, "ftypheix") || at(4, "ftypmif1") || at(4, "ftypmsf1") -> "heic"
            else -> kind.extension
        }
    }

    /** [chapters] without the pages that are missing, unreadable, empty or text, so none reaches an archive. Each is counted as skipped. */
    private fun readableChapters(chapters: List<ExportChapter>): List<ExportChapter> =
        chapters.map { chapter ->
            val readable = chapter.pagePaths.filter { mayBePicture(headOf(it.toPath())) }
            report.skippedPages += chapter.pagePaths.size - readable.size
            if (readable.size == chapter.pagePaths.size) chapter else chapter.copy(pagePaths = readable)
        }

    /** Adds the page at [source] as `[stem].[extension]`, or counts it skipped and returns false when it cannot be read. */
    private fun addPage(
        zip: Archive,
        stem: String,
        source: String,
    ): Boolean {
        val path = source.toPath()
        val head = headOf(path)
        if (!mayBePicture(head)) {
            report.skippedPages++
            return false
        }
        return try {
            zip.file("$stem.${cbzExtension(probe.kindOf(path), head!!)}", path)
            true
        } catch (_: UnreadablePage) {
            report.skippedPages++
            false
        }
    }

    // One archive for each chapter, named "Title - 0017.cbz" so the names sort in reading order.
    private suspend fun writeCbzPerChapter(
        job: ExportJob,
        tick: ExportTick,
        extension: String = "cbz",
        withComicInfo: Boolean = job.includeComicInfo,
    ): List<Path> {
        val meta = job.metadata
        val used = mutableSetOf<String>()
        val titleBase = ExportNames.sanitizeFileName(meta.title, TITLE_NAME_LENGTH)
        val numbers = numberNames(job.chapters)
        val chapters = readableChapters(job.chapters)
        val totalPages = pageTotal(chapters)
        val written = ArrayList<Path>()
        var open: Archive? = null
        var pagesDone = 0
        try {
            if (totalPages == 0) throw ExportException("None of these pages could be read.")
            for ((c, chapter) in chapters.withIndex()) {
                if (chapter.pagePaths.isEmpty()) {
                    report.notes += "${chapter.label} has no readable page and was left out."
                    tick(c + 1, fraction(pagesDone, totalPages))
                    continue
                }
                val name = ExportNames.uniqueFileName("$titleBase - ${numbers[c]}", extension, used)
                val out = Archive(job.outputDir.toPath() / name)
                open = out
                written += out.path
                if (withComicInfo) {
                    out.text(
                        "ComicInfo.xml",
                        ExportMarkup.comicInfoXml(
                            series = meta.title,
                            title = chapter.label,
                            number = ExportNames.chapterNumberFromLabel(chapter.label),
                            pageCount = chapter.pagePaths.size,
                            summary = meta.summary,
                            writer = meta.author,
                            genres = meta.genres,
                            rightToLeft = meta.rightToLeft,
                            languageIso = meta.language,
                            year = ExportMarkup.utcFields(clock.now().toEpochMilliseconds()).year,
                            pages = if (chapter.pagePaths.isEmpty()) emptyList() else listOf(ComicInfoPage(0, frontCover = true)),
                        ),
                    )
                }
                val pageDigits = digits(chapter.pagePaths.size)
                var inChapter = 0
                for (source in chapter.pagePaths) {
                    if (addPage(out, pad(inChapter + 1, pageDigits), source)) inChapter++
                    pagesDone++
                    checkpoint()
                    tick(c, fraction(pagesDone, totalPages))
                }
                out.close()
                open = null
                tick(c + 1, fraction(pagesDone, totalPages))
            }
            return written
        } catch (e: Throwable) {
            open?.discard()
            for (path in written) deleteQuietly(path)
            throw e
        }
    }

    // An EPUB page image: the original file, or a re-encoded copy in the scratch folder.
    private class EpubImage(
        val path: Path,
        val kind: ImageKind,
        val width: Int,
        val height: Int,
        val temporary: Boolean,
    )

    private var scratchCount = 0 // Per export: this instance serves one call.

    private fun prepareEpubImage(
        job: ExportJob,
        source: Path,
    ): EpubImage? {
        val kind = probe.kindOf(source)
        if (kind.isEpubSafe) {
            val size = probe.sizeOf(source, kind)
            if (size != null) return EpubImage(source, kind, size.width, size.height, temporary = false)
        }
        // WebP and anything else an e-reader may reject becomes JPEG or PNG; an unreadable page is skipped, not fatal.
        val scratch = scratchOf(job)
        fileSystem.createDirectories(scratch)
        val target = scratch / "p${scratchCount++}"
        val result = transcoder.transcode(source, target, lossless = probe.isLossless(source, kind)) ?: return null
        return EpubImage(target, result.kind, result.width, result.height, temporary = true)
    }

    private fun addImage(
        zip: Archive,
        name: String,
        image: EpubImage,
    ) {
        zip.file(name, image.path)
        if (image.temporary) deleteQuietly(image.path)
    }

    private fun writeEpubPreamble(zip: Archive) {
        // Must be the first entry, stored, with no extra field.
        zip.bytes("mimetype", ExportMarkup.EPUB_MIMETYPE.encodeToByteArray())
        zip.text("META-INF/container.xml", ExportMarkup.epubContainerXml)
    }

    private fun writeEpubIndex(
        zip: Archive,
        meta: ExportMetadata,
        items: List<EpubItem>,
        spine: List<String>,
        nav: List<EpubNavEntry>,
        fixedLayout: Boolean,
        coverId: String?,
        landmarks: List<EpubNavEntry> = emptyList(),
    ) {
        zip.text("OEBPS/nav.xhtml", ExportMarkup.epubNav(meta.title, meta.language, nav, landmarks, meta.rightToLeft))
        zip.text("OEBPS/toc.ncx", ExportMarkup.epubNcx(meta.identifier, meta.title, nav))
        zip.text(
            "OEBPS/content.opf",
            ExportMarkup.epubOpf(meta, items, spine, fixedLayout, clock.now().toEpochMilliseconds(), coverId),
        )
    }

    private val navItems =
        listOf(
            EpubItem("nav", "nav.xhtml", "application/xhtml+xml", "nav"),
            EpubItem("ncx", "toc.ncx", "application/x-dtbncx+xml"),
        )

    // The cover as it sits in the package.
    private class CoverInfo(
        val id: String,
        val href: String,
        val width: Int,
        val height: Int,
    )

    /** Adds the job's cover when it decodes and returns where it is. */
    private fun addCover(
        zip: Archive,
        job: ExportJob,
        items: MutableList<EpubItem>,
    ): CoverInfo? {
        val coverPath = job.coverPath ?: return null
        val cover = prepareEpubImage(job, coverPath.toPath()) ?: return null
        val id = "cover-image"
        val href = "images/cover.${cover.kind.extension}"
        addImage(zip, "OEBPS/$href", cover)
        items += EpubItem(id, href, cover.kind.mediaType, "cover-image")
        return CoverInfo(id, href, cover.width, cover.height)
    }

    // The size of the first readable page, for the front pages of a comic that has no cover of its own.
    private fun firstPageSize(job: ExportJob): Pair<Int, Int>? {
        for (chapter in job.chapters) {
            for (source in chapter.pagePaths) {
                val path = source.toPath()
                val size = runCatching { probe.sizeOf(path, probe.kindOf(path)) }.getOrNull()
                if (size != null && size.width > 0 && size.height > 0) return size.width to size.height
            }
        }
        return null
    }

    private suspend fun writeComicEpub(
        job: ExportJob,
        tick: ExportTick,
    ): List<Path> {
        val meta = job.metadata
        val name = ExportNames.uniqueFileName(baseName(job), "epub", mutableSetOf())
        val zip = Archive(job.outputDir.toPath() / name)
        try {
            writeEpubPreamble(zip)
            val items = ArrayList(navItems)
            val spine = ArrayList<String>()
            val nav = ArrayList<EpubNavEntry>()
            val landmarks = ArrayList<EpubNavEntry>()
            val cover = addCover(zip, job, items)
            var coverId = cover?.id
            val (width, height) = cover?.let { it.width to it.height } ?: firstPageSize(job) ?: (FALLBACK_WIDTH to FALLBACK_HEIGHT)
            // The front of the book: the cover, the title page and the contents, each on a page the size of the pictures.
            if (cover != null) {
                zip.text(
                    "OEBPS/pages/cover.xhtml",
                    ExportMarkup.fixedPageXhtml(meta.title, meta.language, "../${cover.href}", cover.width, cover.height),
                )
                items += EpubItem("page-cover", "pages/cover.xhtml", "application/xhtml+xml")
                spine += "page-cover"
                landmarks += EpubNavEntry("cover", "pages/cover.xhtml")
            }
            zip.text("OEBPS/pages/title.xhtml", ExportMarkup.fixedTitlePageXhtml(meta, width, height))
            items += EpubItem("page-title", "pages/title.xhtml", "application/xhtml+xml")
            spine += "page-title"
            val chapterPages = job.chapters.indices.map { "pages/chapter${pad(it + 1, 4)}.xhtml" }
            // The contents list only the chapters that got a page, so it is written once they are known, and sits where it was.
            val contentsAt = spine.size
            val totalPages = pageTotal(job.chapters)
            var pagesDone = 0
            for ((c, chapter) in job.chapters.withIndex()) {
                var firstPage = true
                for ((p, source) in chapter.pagePaths.withIndex()) {
                    val image = prepareEpubImage(job, source.toPath())
                    pagesDone++
                    if (image == null) report.skippedPages++
                    if (image != null) {
                        if (firstPage) {
                            // A page of its own before the chapter: its number and its name.
                            zip.text(
                                "OEBPS/${chapterPages[c]}",
                                ExportMarkup.fixedChapterPageXhtml(chapter.label, meta.language, width, height, meta.rightToLeft),
                            )
                            items += EpubItem("chapter-${pad(c + 1, 4)}", chapterPages[c], "application/xhtml+xml")
                            spine += "chapter-${pad(c + 1, 4)}"
                            nav += EpubNavEntry(chapter.label, chapterPages[c])
                            if (landmarks.none { it.label == "bodymatter" }) landmarks += EpubNavEntry("bodymatter", chapterPages[c])
                            firstPage = false
                        }
                        val stem = "c${pad(c + 1, 4)}p${pad(p + 1, 4)}"
                        val imageHref = "images/$stem.${image.kind.extension}"
                        val pageHref = "pages/$stem.xhtml"
                        addImage(zip, "OEBPS/$imageHref", image)
                        zip.text(
                            "OEBPS/$pageHref",
                            ExportMarkup.fixedPageXhtml(chapter.label, meta.language, "../$imageHref", image.width, image.height),
                        )
                        // No separate cover: the first page stands in.
                        val isCover = coverId == null
                        if (isCover) coverId = "img-$stem"
                        items += EpubItem("img-$stem", imageHref, image.kind.mediaType, if (isCover) "cover-image" else null)
                        items += EpubItem("page-$stem", pageHref, "application/xhtml+xml")
                        spine += "page-$stem"
                    }
                    checkpoint()
                    tick(c, fraction(pagesDone, totalPages))
                }
                tick(c + 1, fraction(pagesDone, totalPages))
            }
            if (spine.none { it.startsWith("page-c") }) throw ExportException("None of these pages could be read.")
            if (nav.size > 1) {
                val rows = nav.map { EpubNavEntry(it.label, it.href.substringAfterLast('/')) }
                zip.text(
                    "OEBPS/pages/contents.xhtml",
                    ExportMarkup.fixedContentsPageXhtml(meta.title, meta.language, "Contents", rows, width, height, meta.rightToLeft),
                )
                items += EpubItem("page-contents", "pages/contents.xhtml", "application/xhtml+xml")
                spine.add(contentsAt, "page-contents")
                landmarks.add(
                    landmarks.indexOfFirst { it.label == "bodymatter" }.let {
                        if (it <
                            0
                        ) {
                            landmarks.size
                        } else {
                            it
                        }
                    },
                    EpubNavEntry("toc", "pages/contents.xhtml"),
                )
            }
            writeEpubIndex(zip, meta, items, spine, nav, fixedLayout = true, coverId = coverId, landmarks = landmarks)
            zip.close()
            return listOf(zip.path)
        } catch (e: Throwable) {
            zip.discard()
            throw e
        }
    }

    private suspend fun writeNovelEpub(
        job: ExportJob,
        tick: ExportTick,
    ): List<Path> {
        val meta = job.metadata
        val name = ExportNames.uniqueFileName(baseName(job), "epub", mutableSetOf())
        val zip = Archive(job.outputDir.toPath() / name)
        try {
            writeEpubPreamble(zip)
            zip.text("OEBPS/style.css", ExportMarkup.epubNovelCss)
            val items = ArrayList(navItems)
            items += EpubItem("css", "style.css", "text/css")
            val cover = addCover(zip, job, items)
            val spine = ArrayList<String>()
            val nav = ArrayList<EpubNavEntry>()
            val landmarks = ArrayList<EpubNavEntry>()
            // The front of the book: the cover, the title page, and the contents as a page of its own.
            if (cover != null) {
                zip.text(
                    "OEBPS/text/cover.xhtml",
                    ExportMarkup.coverPageXhtml(meta.title, meta.language, "../${cover.href}", meta.rightToLeft),
                )
                items += EpubItem("cover-page", "text/cover.xhtml", "application/xhtml+xml")
                spine += "cover-page"
                landmarks += EpubNavEntry("cover", "text/cover.xhtml")
            }
            zip.text("OEBPS/text/title.xhtml", ExportMarkup.titlePageXhtml(meta))
            items += EpubItem("title-page", "text/title.xhtml", "application/xhtml+xml")
            spine += "title-page"
            val hrefs = job.chapters.indices.map { "text/ch${pad(it + 1, 4)}.xhtml" }
            if (job.chapters.size > 1) {
                val rows = job.chapters.mapIndexed { c, chapter -> EpubNavEntry(chapter.label, hrefs[c].substringAfterLast('/')) }
                zip.text(
                    "OEBPS/text/contents.xhtml",
                    ExportMarkup.contentsPageXhtml(meta.title, meta.language, "Contents", rows, meta.rightToLeft),
                )
                items += EpubItem("contents-page", "text/contents.xhtml", "application/xhtml+xml")
                spine += "contents-page"
                landmarks += EpubNavEntry("toc", "text/contents.xhtml")
            }
            landmarks += EpubNavEntry("bodymatter", hrefs.first())
            val total = job.chapters.size
            for ((c, chapter) in job.chapters.withIndex()) {
                val text = chapter.textPath?.let { fileSystem.read(it.toPath()) { readUtf8() } }.orEmpty()
                val id = "ch${pad(c + 1, 4)}"
                zip.text(
                    "OEBPS/${hrefs[c]}",
                    ExportMarkup.novelChapterXhtml(chapter.label, meta.language, ExportMarkup.splitParagraphs(text), meta.rightToLeft),
                )
                items += EpubItem(id, hrefs[c], "application/xhtml+xml")
                spine += id
                nav += EpubNavEntry(chapter.label, hrefs[c])
                checkpoint()
                tick(c + 1, (c + 1).toDouble() / total)
            }
            writeEpubIndex(zip, meta, items, spine, nav, fixedLayout = false, coverId = cover?.id, landmarks = landmarks)
            zip.close()
            return listOf(zip.path)
        } catch (e: Throwable) {
            zip.discard()
            throw e
        }
    }

    // A file written as it is made: its sink, closed on success and deleted with its contents when the export fails or is cancelled.
    private inner class OutFile(
        val path: Path,
    ) {
        val sink = fileSystem.sink(path).buffer()
        private var closed = false

        fun close() {
            closed = true
            sink.close()
        }

        fun discard() {
            if (!closed) {
                closed = true
                try {
                    sink.close()
                } catch (_: IOException) {
                    // Already closed or never opened.
                }
            }
            deleteQuietly(path)
        }
    }

    // A page's picture as a PDF holds it: the file itself when it is a JPEG or a plain PNG, else a re-encoded opaque JPEG.
    private fun pdfImage(
        job: ExportJob,
        source: Path,
    ): PdfImage? {
        val bytes =
            try {
                fileSystem.read(source) { readByteArray() }
            } catch (_: IOException) {
                return null
            }
        PdfImages.of(bytes, ImageKind.of(bytes.copyOf(minOf(bytes.size, KIND_HEAD))))?.let { return it }
        val scratch = scratchOf(job)
        fileSystem.createDirectories(scratch)
        val target = scratch / "p${scratchCount++}"
        val result =
            transcoder.transcode(source, target, opaque = true, lossless = probe.isLossless(source, probe.kindOf(source))) ?: return null
        val converted =
            try {
                fileSystem.read(target) { readByteArray() }
            } catch (_: IOException) {
                null
            } finally {
                deleteQuietly(target)
            }
        return converted?.let { PdfImages.of(it, result.kind) }
    }

    private suspend fun writeComicPdf(
        job: ExportJob,
        tick: ExportTick,
    ): List<Path> {
        val meta = job.metadata
        val name = ExportNames.uniqueFileName(baseName(job), "pdf", mutableSetOf())
        val file = OutFile(job.outputDir.toPath() / name)
        try {
            val pdf = PdfWriter(file.sink)
            val bookmarks = ArrayList<PdfBookmark>()
            // The cover is the first page, with a bookmark of its own.
            job.coverPath?.let { cover -> pdfImage(job, cover.toPath()) }?.let { image ->
                bookmarks +=
                    PdfBookmark(meta.title, pdf.addPage(image))
            }
            val totalPages = pageTotal(job.chapters)
            var pagesDone = 0
            for ((c, chapter) in job.chapters.withIndex()) {
                var firstPage: Int? = null
                for (source in chapter.pagePaths) {
                    // A page that cannot be read is left out, as in an EPUB; a PDF with no page at all is an error below.
                    val image = pdfImage(job, source.toPath())
                    if (image == null) {
                        report.skippedPages++
                    } else {
                        val page = pdf.addPage(image)
                        if (firstPage == null) firstPage = page
                    }
                    pagesDone++
                    checkpoint()
                    tick(c, fraction(pagesDone, totalPages))
                }
                firstPage?.let { bookmarks += PdfBookmark(chapter.label, it) }
                tick(c + 1, fraction(pagesDone, totalPages))
            }
            pdf.finish(PdfInfo(meta.title, meta.author, meta.summary, clock.now().toEpochMilliseconds()), bookmarks, meta.rightToLeft)
            file.close()
            return listOf(file.path)
        } catch (e: Throwable) {
            file.discard()
            throw e
        }
    }

    // The cover as a `data:` address for a single file page, or null when it is missing, not a picture, or too big to carry along.
    private fun coverDataUri(job: ExportJob): String? {
        val path = job.coverPath?.toPath() ?: return null
        val bytes =
            try {
                fileSystem.read(path) { readByteArray() }
            } catch (_: IOException) {
                return null
            }
        if (bytes.isEmpty() || bytes.size > MAX_INLINE_COVER) return null
        val kind = ImageKind.of(bytes.copyOf(minOf(bytes.size, KIND_HEAD)))
        if (kind == ImageKind.Unknown) return null
        return "data:${kind.mediaType};base64," + bytes.toByteString().base64()
    }

    private fun chapterText(chapter: ExportChapter): String =
        chapter.textPath?.let { fileSystem.read(it.toPath()) { readUtf8() } }.orEmpty()

    private suspend fun writeNovelHtml(
        job: ExportJob,
        tick: ExportTick,
    ): List<Path> {
        val meta = job.metadata
        val name = ExportNames.uniqueFileName(baseName(job), "html", mutableSetOf())
        val file = OutFile(job.outputDir.toPath() / name)
        try {
            file.sink.writeUtf8(
                NovelDocuments.htmlHead(
                    meta.title,
                    meta.author,
                    meta.summary,
                    meta.language,
                    coverDataUri(job),
                    job.chapters.map { it.label },
                    meta.genres,
                    meta.rightToLeft,
                ),
            )
            for ((c, chapter) in job.chapters.withIndex()) {
                file.sink.writeUtf8(
                    NovelDocuments.htmlChapter(
                        c + 1,
                        chapter.label,
                        ExportMarkup.splitParagraphs(chapterText(chapter)),
                        job.chapters.size > 1,
                    ),
                )
                checkpoint()
                tick(c + 1, fraction(c + 1, job.chapters.size))
            }
            file.sink.writeUtf8(NovelDocuments.HTML_TAIL)
            file.close()
            return listOf(file.path)
        } catch (e: Throwable) {
            file.discard()
            throw e
        }
    }

    /**
     * A novel as a book set in pages: the platform sets the type, [NovelPdfComposer] decides the pages (twice, so the contents can say
     * which page each chapter is on), and [PdfPatcher] adds what the platform's writer cannot: bookmarks, page numbers as a book has
     * them, links from the contents, the direction and the details.
     */
    private suspend fun writeNovelPdf(
        job: ExportJob,
        tick: ExportTick,
    ): List<Path> {
        val meta = job.metadata
        if (bookPlatform === NoBookPlatform) throw ExportException("A novel cannot be made into a PDF on this device.")
        val name = ExportNames.uniqueFileName(baseName(job), "pdf", mutableSetOf())
        val target = job.outputDir.toPath() / name
        val typesetter =
            try {
                bookPlatform.typesetter(meta.language)
            } catch (e: UnsupportedOperationException) {
                throw ExportException("A novel cannot be made into a PDF on this device.")
            }
        val chapters = job.chapters.map { chapter -> NovelPdfChapter(chapter.label) { ExportMarkup.splitParagraphs(chapterText(chapter)) } }
        val book =
            NovelPdfBook(
                meta.title,
                meta.author,
                meta.summary,
                meta.genres,
                meta.language,
                meta.rightToLeft,
                job.coverPath,
                dateInWords(clock.now().toEpochMilliseconds()),
                chapters,
            )
        val composer = NovelPdfComposer(typesetter)
        val total = chapters.size

        // First the pages are set without drawing, to learn where each chapter falls.
        report.stage = ExportStage.Preparing
        val first =
            composer.compose(book, null, null) { done ->
                checkpoint()
                tick(done, SETTING_SHARE * done / total)
            }

        report.stage = ExportStage.Writing
        val sink = bookPlatform.openDocument(target.toString(), BookDocumentInfo(meta.title, meta.author, meta.summary, meta.language))
        val layout =
            try {
                composer
                    .compose(book, sink, first) { done ->
                        checkpoint()
                        tick(done, SETTING_SHARE + (1 - SETTING_SHARE) * done / total)
                    }.also { sink.finish() }
            } catch (e: Throwable) {
                try {
                    sink.cancel()
                } catch (_: Exception) {
                    // Nothing more to undo.
                }
                throw e
            }
        if (layout.pageCount != first.pageCount) report.notes += "The page numbers in the contents may be a little off."

        try {
            val patch =
                PdfPatch(
                    title = meta.title,
                    author = meta.author,
                    subject = meta.summary,
                    keywords =
                        meta.genres
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .joinToString(", ")
                            .ifEmpty { null },
                    language = meta.language,
                    rightToLeft = meta.rightToLeft,
                    outline = layout.outline(book),
                    labels = layout.pageLabels(),
                    links = layout.links,
                    nowEpochMillis = clock.now().toEpochMilliseconds(),
                )
            val update = fileSystem.openReadOnly(target).use { handle -> PdfPatcher.update(FilePdfSource(handle), patch) }
            if (update == null) {
                report.notes += "Bookmarks and page numbers could not be added to this PDF."
            } else {
                fileSystem.appendingSink(target).buffer().use { it.write(update) }
            }
        } catch (e: IOException) {
            deleteQuietly(target)
            throw ExportException("The PDF could not be finished: ${e.message}")
        }
        return listOf(target)
    }

    private fun dateInWords(epochMillis: Long): String {
        val t = ExportMarkup.utcFields(epochMillis)
        return "${t.day} ${MONTHS[t.month - 1]} ${t.year}"
    }

    private suspend fun writeNovelText(
        job: ExportJob,
        tick: ExportTick,
    ): List<Path> {
        val meta = job.metadata
        val name = ExportNames.uniqueFileName(baseName(job), "txt", mutableSetOf())
        val file = OutFile(job.outputDir.toPath() / name)
        try {
            file.sink.writeUtf8(NovelDocuments.textHead(meta.title, meta.author, meta.summary, meta.genres, job.chapters.map { it.label }))
            for ((c, chapter) in job.chapters.withIndex()) {
                file.sink.writeUtf8(NovelDocuments.textChapter(chapter.label, ExportMarkup.splitParagraphs(chapterText(chapter))))
                checkpoint()
                tick(c + 1, fraction(c + 1, job.chapters.size))
            }
            file.close()
            return listOf(file.path)
        } catch (e: Throwable) {
            file.discard()
            throw e
        }
    }

    private companion object {
        const val SCRATCH = ".scratch"
        const val KIND_HEAD = 16
        const val HEAD_BYTES = 64
        const val MAX_INLINE_COVER = 8 * 1024 * 1024

        /** The share of a PDF book's bar that setting the pages takes, before the drawing starts. */
        const val SETTING_SHARE = 0.35
        val MONTHS =
            listOf(
                "January",
                "February",
                "March",
                "April",
                "May",
                "June",
                "July",
                "August",
                "September",
                "October",
                "November",
                "December",
            )
        const val FALLBACK_WIDTH = 1200
        const val FALLBACK_HEIGHT = 1800
        const val CHAPTER_NAME_LENGTH = 60
        const val CBZ_CHAPTER_DIGITS = 4
        const val TITLE_NAME_LENGTH = 80
    }
}
