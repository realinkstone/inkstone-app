package moe.boundless.data.local

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Breadcrumbs
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.text.NaturalSort
import moe.boundless.data.local.format.ArchiveTooLargeException
import moe.boundless.data.local.format.ComicInfo
import moe.boundless.data.local.format.ComicInfoReader
import moe.boundless.data.local.format.DetectedFormat
import moe.boundless.data.local.format.EpubChapter
import moe.boundless.data.local.format.EpubException
import moe.boundless.data.local.format.EpubPictureBook
import moe.boundless.data.local.format.EpubPictureChapter
import moe.boundless.data.local.format.EpubReader
import moe.boundless.data.local.format.FormatDetection
import moe.boundless.data.local.format.MobiException
import moe.boundless.data.local.format.MobiReader
import moe.boundless.data.local.format.PlainText
import moe.boundless.data.local.format.UnsafeArchiveException
import moe.boundless.data.local.format.ZipKind
import okio.FileSystem
import okio.IOException
import okio.Path
import kotlin.random.Random
import kotlin.time.Clock

/** A file the platform has put on this device for the importer to read: a name to show and a path it can open. */
public class PickedFile(
    public val name: String,
    public val path: Path,
    /** A copy the platform made for this import: the importer deletes it when it is done with it. */
    public val temporary: Boolean = false,
)

/** A folder the platform has put on this device for the importer to read: a name to show and a path it can open. */
public class PickedFolder(
    public val name: String,
    public val path: Path,
    /** A copy the platform made for this import: the importer deletes it when it is done. */
    public val temporary: Boolean = false,
)

/** What a picked folder holds, before it is imported. */
public class FolderPreview(
    /** The chapters it would become, in reading order. */
    public val chapterNames: List<String>,
    /** The names among them that are EPUBs made of pictures, which are comics though they look like books. */
    public val pictureBooks: Set<String> = emptySet(),
)

/** Where the chapters of an import go. */
public sealed interface ImportTarget {
    /** A new title with this name. */
    public data class NewTitle(
        val title: String,
    ) : ImportTarget

    /** An existing title, whose chapters the new ones follow. */
    public data class ExistingTitle(
        val seriesId: String,
    ) : ImportTarget
}

/** A picked file the import left out, and why. */
public data class SkippedFile(
    val name: String,
    val reason: String,
)

/** What an import did. */
public data class ImportReport(
    /** The title the files went into; the first of them when books picked together became several titles. */
    val seriesId: String,
    /** How many picked files went in. */
    val imported: Int,
    val skipped: List<SkippedFile>,
    /** Every title the import made or added to, in the order of the files. More than one when books were picked together. */
    val seriesIds: List<String> = listOf(seriesId),
)

/** Brings picked files in as the chapters of one title, or books as titles of their own. */
public interface LocalImporter {
    /**
     * Imports [files] as the chapters of the title [target] names, in natural name order, numbering them after any the title has.
     * A book (EPUB, MOBI) is a whole title, not a chapter of one: books picked together become one title each, named by the book,
     * unless [target] is a title that already exists, which takes every file. An EPUB becomes one chapter for each chapter the book
     * has. A file that cannot be imported is skipped and reported, and the rest still go in; only a pick with nothing importable, a
     * mix of comics and prose, or a title that is gone fails the whole call. [onProgress] hears (done, total) after each file.
     */
    public suspend fun import(
        files: List<PickedFile>,
        target: ImportTarget,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Outcome<ImportReport>

    /** What [folder] would import as, so the reader can choose where it goes. */
    public suspend fun previewFolder(folder: PickedFolder): FolderPreview

    /** The names of the [files] that are EPUBs made of pictures (manga): comics by what is in them, whatever their extension says. */
    public suspend fun pictureBooks(files: List<PickedFile>): Set<String>

    /**
     * Imports a whole [folder]: each folder of pictures in it is a chapter, each book or archive file is a chapter, in natural order
     * of their paths, and a loose `cover` picture in its top folder is the title's cover. The rules of [import] otherwise hold.
     */
    public suspend fun importFolder(
        folder: PickedFolder,
        target: ImportTarget,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Outcome<ImportReport>
}

/** One chapter a watched folder scan imports: a book or archive file, or the pictures of one folder. */
internal sealed interface ChapterSource {
    class File(
        val name: String,
        val path: Path,
    ) : ChapterSource

    class Pictures(
        /** The folder's name, which the chapter is listed under. */
        val name: String,
        val paths: List<Path>,
    ) : ChapterSource
}

/** A chapter a scan imported, with the title details its file carried. */
internal class ImportedChapterResult(
    val chapter: ImportedChapter,
    val author: String?,
    val summary: String?,
)

/**
 * Imports one chapter under ids the caller chose, for a watched folder scan, which numbers and identifies chapters itself and decides
 * the title. Fails with a [LocalImportException] whose message is the sentence to show.
 */
internal interface ChapterImporter {
    suspend fun importChapter(
        source: ChapterSource,
        seriesId: String,
        chapterId: String,
        number: Double,
        medium: LocalMedium,
    ): ImportedChapterResult

    /** Whether the book at [path], called [name], is an EPUB made of pictures (manga), so a comic though its name says book. */
    suspend fun pictureBook(
        path: Path,
        name: String,
    ): Boolean
}

internal class DefaultLocalImporter(
    private val fileSystem: FileSystem,
    private val files: LocalFiles,
    private val library: LocalLibrary,
    private val covers: LocalCovers,
    private val pdf: PdfRasterizer?,
    private val rar: RarExtractor?,
    private val clock: Clock,
    private val dispatchers: DispatcherProvider,
    private val errorLog: ErrorLog,
    private val newId: () -> String = { Random.nextLong().toULong().toString(36) },
) : LocalImporter,
    ChapterImporter {
    override suspend fun importChapter(
        source: ChapterSource,
        seriesId: String,
        chapterId: String,
        number: Double,
        medium: LocalMedium,
    ): ImportedChapterResult =
        withContext(dispatchers.io) {
            val item =
                when (source) {
                    is ChapterSource.Pictures -> {
                        Classified(PickedFile(source.name, source.paths.first()), DetectedFormat.Image, null, source.name, source.paths)
                    }

                    is ChapterSource.File -> {
                        when (val result = classify(PickedFile(source.name, source.path), source.name)) {
                            is Classification.Supported -> result.file
                            is Classification.Unsupported -> throw LocalImportException(result.reason)
                        }
                    }
                }
            if (item.isComic != (medium == LocalMedium.Comics)) {
                throw LocalImportException(
                    "\"${item.file.name}\" is ${if (item.isComic) "a comic" else "prose"} but its folder holds ${if (medium == LocalMedium.Comics) "comics" else "novels"}.",
                )
            }
            val result = importFile(item, seriesId, chapterId, number)
            ImportedChapterResult(result.chapter, result.author, result.summary)
        }

    override suspend fun import(
        files: List<PickedFile>,
        target: ImportTarget,
        onProgress: (done: Int, total: Int) -> Unit,
    ): Outcome<ImportReport> =
        withContext(dispatchers.io) {
            try {
                run(files, target, onProgress)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                errorLog.record("An import failed: ${failure.message.orEmpty()}".trim(), LogLevel.Error)
                Outcome.Failure(AppError.Storage("The files could not be imported: ${failure.message ?: "unknown error"}"))
            } finally {
                for (file in files) if (file.temporary) runCatching { fileSystem.delete(file.path, mustExist = false) }
            }
        }

    override suspend fun previewFolder(folder: PickedFolder): FolderPreview =
        withContext(dispatchers.io) {
            val items = FolderScan.scan(fileSystem, folder.path, folder.name).items
            val pictures =
                items
                    .filter { item ->
                        val file = item.file ?: return@filter false
                        (classify(PickedFile(item.name, file), item.key) as? Classification.Supported)?.file?.pageBook != null
                    }.map { it.name }
                    .toSet()
            FolderPreview(items.map { it.name }, pictures)
        }

    override suspend fun pictureBook(
        path: Path,
        name: String,
    ): Boolean =
        withContext(dispatchers.io) {
            (classify(PickedFile(name, path), name) as? Classification.Supported)?.file?.pageBook != null
        }

    override suspend fun pictureBooks(files: List<PickedFile>): Set<String> =
        withContext(dispatchers.io) {
            files
                .filter { (classify(it, it.name) as? Classification.Supported)?.file?.pageBook != null }
                .map { it.name }
                .toSet()
        }

    override suspend fun importFolder(
        folder: PickedFolder,
        target: ImportTarget,
        onProgress: (done: Int, total: Int) -> Unit,
    ): Outcome<ImportReport> =
        withContext(dispatchers.io) {
            try {
                runFolder(folder, target, onProgress)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                errorLog.record("A folder import failed: ${failure.message.orEmpty()}".trim(), LogLevel.Error)
                Outcome.Failure(AppError.Storage("The folder could not be imported: ${failure.message ?: "unknown error"}"))
            } finally {
                if (folder.temporary) runCatching { fileSystem.deleteRecursively(folder.path, mustExist = false) }
            }
        }

    private suspend fun run(
        picked: List<PickedFile>,
        target: ImportTarget,
        onProgress: (Int, Int) -> Unit,
    ): Outcome<ImportReport> {
        if (picked.isEmpty()) return invalid("No files to import.")
        val skipped = ArrayList<SkippedFile>()
        val classified = ArrayList<Classified>()
        for (file in picked) {
            when (val result = classify(file, file.name)) {
                is Classification.Supported -> classified += result.file
                is Classification.Unsupported -> skipped += SkippedFile(file.name, result.reason)
            }
        }
        return finish(classified, skipped, target, null, onProgress)
    }

    private suspend fun runFolder(
        folder: PickedFolder,
        target: ImportTarget,
        onProgress: (Int, Int) -> Unit,
    ): Outcome<ImportReport> {
        val scan = FolderScan.scan(fileSystem, folder.path, folder.name)
        if (scan.items.isEmpty()) return invalid("This folder has no comics or books in it.")
        val skipped = ArrayList<SkippedFile>()
        val classified = ArrayList<Classified>()
        for (item in scan.items) {
            val file = item.file
            if (file == null) {
                classified += Classified(PickedFile(item.name, item.pictures.first()), DetectedFormat.Image, null, item.key, item.pictures)
                continue
            }
            when (val result = classify(PickedFile(item.name, file), item.key)) {
                is Classification.Supported -> classified += result.file
                is Classification.Unsupported -> skipped += SkippedFile(item.name, result.reason)
            }
        }
        return finish(classified, skipped, target, scan.cover, onProgress)
    }

    private suspend fun finish(
        classified: MutableList<Classified>,
        skipped: MutableList<SkippedFile>,
        target: ImportTarget,
        sidecar: Path?,
        onProgress: (Int, Int) -> Unit,
    ): Outcome<ImportReport> {
        if (classified.isEmpty()) {
            return invalid(
                "None of the picked files are a supported format (CBZ${if (rar != null) ", CBR" else ""}, EPUB, MOBI, TXT, Markdown or an image${if (pdf != null) ", PDF" else ""}).",
            )
        }
        val hasComics = classified.any { it.isComic }
        val hasProse = classified.any { !it.isComic }
        if (hasComics && hasProse) return invalid("Comics and prose can't be imported together; pick one medium at a time.")
        val medium = if (hasProse) LocalMedium.Novel else LocalMedium.Comics
        classified.sortWith { a, b -> NaturalSort.compare(a.sortKey, b.sortKey) }

        val existing =
            when (target) {
                is ImportTarget.ExistingTitle -> library.series(target.seriesId) ?: return invalid("That title no longer exists.")
                is ImportTarget.NewTitle -> null
            }
        if (existing != null && existing.medium != medium) {
            return invalid(
                "This title is ${if (existing.medium == LocalMedium.Novel) "a novel" else "a comic"}; pick matching files to add to it.",
            )
        }

        // Which files share a title. Books are whole titles of their own, so books picked together each get one, named by the book;
        // everything else picked with them (text files) shares the title the reader typed. Into an existing title, every file goes.
        val books = classified.filter { it.isBook }
        val separateBooks = existing == null && books.size >= 2
        val groups: List<List<Classified>> =
            if (separateBooks) {
                books.map { listOf(it) } + listOfNotNull(classified.filter { !it.isBook }.takeIf { it.isNotEmpty() })
            } else {
                listOf(classified)
            }

        var done = 0
        var importedFiles = 0
        val seriesIds = ArrayList<String>()
        groups.forEachIndexed { groupIndex, group ->
            // Books picked together are independent: one that cannot be read (damaged, copy protected) is reported at the end,
            // and the others still go in.
            val result =
                importGroup(
                    group = group,
                    existing = existing,
                    target = target,
                    medium = medium,
                    skipped = skipped,
                    named = separateBooks && group.size == 1 && group.single().isBook,
                    sidecar = sidecar.takeIf { groupIndex == 0 && !separateBooks },
                    onFileDone = {
                        done++
                        onProgress(done, classified.size)
                    },
                )
            if (result != null) {
                seriesIds += result.seriesId
                importedFiles += result.imported
            }
        }
        if (seriesIds.isEmpty()) return invalid(skipped.firstOrNull()?.reason ?: "Nothing could be imported.")
        return Outcome.Success(ImportReport(seriesIds.first(), importedFiles, skipped, seriesIds))
    }

    private class GroupResult(
        val seriesId: String,
        val imported: Int,
    )

    // One title's worth of files: the new title they make, or the existing one they join. Null when none of them could be imported,
    // in which case nothing is left behind and each file has been reported in [skipped].
    private suspend fun importGroup(
        group: List<Classified>,
        existing: ImportedSeries?,
        target: ImportTarget,
        medium: LocalMedium,
        skipped: MutableList<SkippedFile>,
        named: Boolean,
        sidecar: Path?,
        onFileDone: () -> Unit,
    ): GroupResult? {
        val seriesId = existing?.id ?: "local-${clock.now().toEpochMilliseconds()}-${newId()}"
        var nextNumber = if (existing == null) 1.0 else library.maxNumber(seriesId) + 1.0

        var title: String? = null
        var author: String? = existing?.author
        var summary: String? = existing?.summary
        var imported = 0
        val added = ArrayList<ImportedChapter>()
        for (item in group) {
            val chapterId = "chapter-${clock.now().toEpochMilliseconds()}-${newId()}"
            try {
                if (item.isBook) {
                    val book = importBook(item, seriesId, chapterId, nextNumber)
                    if (title == null) title = book.title
                    if (author == null) author = book.author
                    if (summary == null) summary = book.summary
                    added += book.chapters
                    nextNumber += book.chapters.size
                } else {
                    val result = importFile(item, seriesId, chapterId, nextNumber)
                    if (title == null) title = result.title
                    if (author == null) author = result.author
                    if (summary == null) summary = result.summary
                    added += result.chapter
                    nextNumber += 1.0
                }
                imported++
            } catch (cancelled: CancellationException) {
                this.files.deleteChapter(seriesId, chapterId)
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                this.files.deleteChapter(seriesId, chapterId)
                skipped += SkippedFile(item.file.name, reasonOf(failure))
                errorLog.record("Could not import \"${item.file.name}\": ${failure.message.orEmpty()}".trim(), LogLevel.Warning)
            }
            onFileDone()
        }
        if (added.isEmpty()) {
            if (existing == null) this.files.deleteSeries(seriesId)
            return null
        }

        val fileStore = this.files
        // The files are down; if the database refuses the title, they must not stay behind with no record of them.
        try {
            if (existing == null) {
                val typed = (target as ImportTarget.NewTitle).title.trim()
                val name =
                    when {
                        named -> title ?: titleFromFileName(group.single().file.name)
                        else -> typed.ifEmpty { titleFromFileName(group.first().file.name) }
                    }
                library.addSeries(
                    ImportedSeries(
                        seriesId,
                        name,
                        author,
                        summary,
                        null,
                        medium,
                        null,
                        createdAtEpochMillis = clock.now().toEpochMilliseconds(),
                    ),
                )
            } else if (existing.author != author || existing.summary != summary) {
                library.updateDetails(seriesId, existing.title, author, summary)
            }
            for (chapter in added) library.addChapter(chapter)
        } catch (failure: Throwable) {
            withContext(NonCancellable) {
                if (existing == null) {
                    fileStore.deleteSeries(seriesId)
                } else {
                    for (chapter in added) fileStore.deleteChapter(seriesId, chapter.id)
                }
            }
            throw failure
        }
        // A cover problem never fails or undoes an import.
        if (existing == null && sidecar != null) runCatching { keepSidecar(sidecar, seriesId) }
        runCatching { covers.ensure(seriesId) }
        return GroupResult(seriesId, imported)
    }

    private fun keepSidecar(
        sidecar: Path,
        seriesId: String,
    ) {
        val extension = sidecar.name.substringAfterLast('.', "jpg").lowercase()
        fileSystem.createDirectories(files.seriesDir(seriesId))
        fileSystem.copy(sidecar, files.seriesDir(seriesId) / "${LocalCovers.SIDECAR_PREFIX}$extension")
    }

    private fun <T> invalid(message: String): Outcome<T> = Outcome.Failure(AppError.InvalidInput(message))

    private fun reasonOf(failure: Exception): String =
        when (failure) {
            is EpubException -> failure.message.orEmpty()
            is MobiException -> failure.message.orEmpty()
            is UnsafeArchiveException -> failure.message.orEmpty()
            is ArchiveTooLargeException -> failure.message.orEmpty()
            is LocalImportException -> failure.message.orEmpty()
            is IOException -> "This file could not be read."
            else -> "This file could not be imported."
        }

    // ---- classifying

    private class Classified(
        val file: PickedFile,
        val format: DetectedFormat,
        val zipKind: ZipKind?,
        /** What the chapters are put in order by: a picked file's name, or a scanned item's path below the folder. */
        val sortKey: String = file.name,
        /** The pages of a folder of pictures, which has no file of its own. */
        val pictures: List<Path>? = null,
        /** An EPUB made of pictures (manga): a book to pick and name like one, but its chapters are comic pages. */
        val pageBook: EpubPictureBook? = null,
    ) {
        /** A whole book rather than one chapter of something. */
        val isBook: Boolean get() = (format == DetectedFormat.Zip && zipKind == ZipKind.Epub) || format == DetectedFormat.Mobi

        val isComic: Boolean get() =
            pictures != null || pageBook != null || (format == DetectedFormat.Zip && zipKind == ZipKind.Cbz) ||
                format == DetectedFormat.Rar ||
                format == DetectedFormat.Pdf ||
                format == DetectedFormat.Image
    }

    private sealed interface Classification {
        class Supported(
            val file: Classified,
        ) : Classification

        class Unsupported(
            val reason: String,
        ) : Classification
    }

    private fun classify(
        file: PickedFile,
        sortKey: String,
    ): Classification {
        val head =
            try {
                fileSystem.read(file.path) {
                    readByteArray(
                        minOf(
                            HEAD_BYTES.toLong(),
                            maxOf(
                                0L,
                                fileSystem.metadataOrNull(file.path)?.size ?: 0L,
                            ),
                        ),
                    )
                }
            } catch (_: IOException) {
                return Classification.Unsupported("This file could not be read.")
            }
        val format = FormatDetection.detect(head, file.name)
        return when (format) {
            DetectedFormat.Zip -> {
                val archive = ZipArchive(fileSystem, file.path)
                val kind =
                    try {
                        FormatDetection.zipKind(archive.names())
                    } catch (_: Exception) {
                        return Classification.Unsupported("This archive could not be read.")
                    }
                // A book that cannot be opened here is no picture book; the import reports what is wrong with it.
                val pageBook = if (kind == ZipKind.Epub) runCatching { EpubReader.pictures(archive) }.getOrNull() else null
                Classification.Supported(Classified(file, format, kind, sortKey, pageBook = pageBook))
            }

            DetectedFormat.Rar -> {
                if (rar == null) {
                    Classification.Unsupported("CBR (RAR) files can't be imported yet. Convert it to CBZ first.")
                } else {
                    Classification.Supported(Classified(file, format, null, sortKey))
                }
            }

            DetectedFormat.Pdf -> {
                if (pdf == null) {
                    Classification.Unsupported("PDF files can't be imported on this device.")
                } else {
                    Classification.Supported(Classified(file, format, null, sortKey))
                }
            }

            DetectedFormat.Mobi, DetectedFormat.Image, DetectedFormat.Text -> {
                Classification.Supported(Classified(file, format, null, sortKey))
            }

            DetectedFormat.Unknown -> {
                Classification.Unsupported("This type of file isn't supported.")
            }
        }
    }

    // ---- one file

    private class ImportedFile(
        val chapter: ImportedChapter,
        val author: String? = null,
        val summary: String? = null,
        /** The book's own title, when the file carries one. */
        val title: String? = null,
    )

    /** An EPUB imported chapter by chapter. */
    private class ImportedBook(
        val chapters: List<ImportedChapter>,
        val title: String?,
        val author: String?,
        val summary: String?,
    )

    private suspend fun importFile(
        item: Classified,
        seriesId: String,
        chapterId: String,
        number: Double,
    ): ImportedFile {
        val now = clock.now().toEpochMilliseconds()
        val name = item.file.name
        val size = fileSystem.metadataOrNull(item.file.path)?.size ?: 0L
        Breadcrumbs.note("Import: $name (${item.format}, ${size / BYTES_PER_MB} MB)")

        fun chapter(
            title: String,
            format: ImportedFormat,
            pageCount: Int?,
            prose: Boolean,
            bytes: Long,
        ) = ImportedChapter(chapterId, seriesId, title, number, format, pageCount, prose, bytes, name, createdAtEpochMillis = now)

        when {
            item.pictures != null -> {
                val dir = files.prepareChapter(seriesId, chapterId)
                var bytes = 0L
                item.pictures.forEachIndexed { index, picture ->
                    fileSystem.copy(picture, dir / "${(index + 1).toString().padStart(PAGE_DIGITS, '0')}_${safeFileName(picture.name)}")
                    bytes += fileSystem.metadataOrNull(picture)?.size ?: 0L
                }
                return ImportedFile(
                    chapter(
                        item.file.name
                            .replace('_', ' ')
                            .trim(),
                        ImportedFormat.Image,
                        item.pictures.size,
                        false,
                        bytes,
                    ),
                )
            }

            item.format == DetectedFormat.Zip && item.zipKind == ZipKind.Cbz -> {
                val dir = files.prepareChapter(seriesId, chapterId)
                ZipArchive(fileSystem, item.file.path).extractTo(dir)
                val pages = files.pageFiles(dir)
                if (pages.isEmpty()) throw LocalImportException("This archive has no pictures in it.")
                val bytes = pages.sumOf { fileSystem.metadataOrNull(it)?.size ?: 0L }
                val info = files.comicInfoFile(dir)?.let { path -> ComicInfoReader.read(fileSystem.read(path) { readByteArray() }) }
                return ImportedFile(
                    chapter(info?.title ?: titleFromFileName(name), ImportedFormat.Cbz, pages.size, false, bytes),
                    info?.author,
                    info?.summary,
                )
            }

            item.format == DetectedFormat.Rar -> {
                val extractor = checkNotNull(rar)
                val dir = files.prepareChapter(seriesId, chapterId)
                try {
                    extractor.extract(item.file.path, dir)
                } catch (failure: RarException) {
                    throw LocalImportException(failure.message.orEmpty())
                }
                val pages = files.pageFiles(dir)
                if (pages.isEmpty()) throw LocalImportException("This archive has no pictures in it.")
                val bytes = pages.sumOf { fileSystem.metadataOrNull(it)?.size ?: 0L }
                val info = files.comicInfoFile(dir)?.let { path -> ComicInfoReader.read(fileSystem.read(path) { readByteArray() }) }
                return ImportedFile(
                    chapter(info?.title ?: titleFromFileName(name), ImportedFormat.Cbr, pages.size, false, bytes),
                    info?.author,
                    info?.summary,
                )
            }

            item.pageBook != null -> {
                // A picture book here is one chapter, the volume: a watched folder's layout makes the title, as it does for a CBZ.
                val dir = files.prepareChapter(seriesId, chapterId)
                val (pages, bytes) = copyPictures(ZipArchive(fileSystem, item.file.path), item.pageBook.pages, dir)
                return ImportedFile(
                    chapter(titleFromFileName(name), ImportedFormat.Image, pages, false, bytes),
                    item.pageBook.author,
                    item.pageBook.summary,
                )
            }

            item.format == DetectedFormat.Zip -> {
                // One file is one chapter here: a watched folder's own layout makes the title, and each book is a chapter of it.
                val archive = ZipArchive(fileSystem, item.file.path)
                val book = EpubReader.read(archive)
                if (book.chapters.isEmpty()) throw LocalImportException("This EPUB has no readable text.")
                val body = book.joinedText()
                val dir = files.prepareChapter(seriesId, chapterId)
                writeText(dir / BODY_FILE, body)
                book.coverPath?.let { path -> archive.read(path)?.let { writeBytes(dir / COVER_CANDIDATE, it) } }
                return ImportedFile(
                    chapter(book.title ?: titleFromFileName(name), ImportedFormat.Epub, null, true, body.length.toLong()),
                    book.author,
                    book.summary,
                    book.title,
                )
            }

            item.format == DetectedFormat.Mobi -> {
                val book = MobiReader.read(fileSystem.read(item.file.path) { readByteArray() })
                val dir = files.prepareChapter(seriesId, chapterId)
                writeText(dir / BODY_FILE, book.text)
                book.cover?.let { writeBytes(dir / COVER_CANDIDATE, it) }
                return ImportedFile(
                    chapter(book.title ?: titleFromFileName(name), ImportedFormat.Mobi, null, true, book.text.length.toLong()),
                    book.author,
                    title = book.title,
                )
            }

            item.format == DetectedFormat.Text -> {
                val bytes = fileSystem.read(item.file.path) { readByteArray() }
                val text = if (name.lowercase().endsWith(".md")) PlainText.markdown(bytes) else PlainText.text(bytes)
                val dir = files.prepareChapter(seriesId, chapterId)
                writeText(dir / BODY_FILE, text)
                return ImportedFile(chapter(titleFromFileName(name), ImportedFormat.Text, null, true, size))
            }

            item.format == DetectedFormat.Pdf -> {
                val rasterizer = checkNotNull(pdf)
                val pages =
                    rasterizer.pageCount(item.file.path)
                        ?: throw LocalImportException("This PDF could not be opened. It may be protected by a password.")
                val dir = files.prepareChapter(seriesId, chapterId)
                // The original is kept beside its pages, so a big PDF needs its own size and room for the pictures drawn from it.
                val room = rasterizer.freeBytes(dir / PDF_SOURCE)
                if (room != null && room < size + PDF_ROOM_BYTES) {
                    files.deleteChapter(seriesId, chapterId)
                    throw LocalImportException(
                        "There is not enough free storage on this device to import this PDF (${size / BYTES_PER_MB} MB, and about " +
                            "${PDF_ROOM_BYTES / BYTES_PER_MB} MB more for its pages).",
                    )
                }
                fileSystem.copy(item.file.path, dir / PDF_SOURCE)
                return ImportedFile(chapter(titleFromFileName(name), ImportedFormat.Pdf, pages, false, size))
            }

            else -> {
                // A single loose picture: the copy already is the one page.
                val dir = files.prepareChapter(seriesId, chapterId)
                fileSystem.copy(item.file.path, dir / safeFileName(name))
                return ImportedFile(chapter(titleFromFileName(name), ImportedFormat.Image, 1, false, size))
            }
        }
    }

    /** What a book gives the importer, whatever its format. */
    private class BookParts(
        val title: String?,
        val author: String?,
        val summary: String?,
        val chapters: List<EpubChapter>,
        val cover: ByteArray?,
        val format: ImportedFormat,
    )

    private fun readBook(item: Classified): BookParts =
        if (item.format == DetectedFormat.Mobi) {
            val book = MobiReader.read(fileSystem.read(item.file.path) { readByteArray() })
            BookParts(
                book.title,
                book.author,
                null,
                book.chapters.ifEmpty {
                    listOf(EpubChapter(book.title.orEmpty(), book.text))
                },
                book.cover,
                ImportedFormat.Mobi,
            )
        } else {
            val archive = ZipArchive(fileSystem, item.file.path)
            val book = EpubReader.read(archive)
            if (book.chapters.isEmpty()) throw LocalImportException("This EPUB has no readable text.")
            BookParts(book.title, book.author, book.summary, book.chapters, book.coverPath?.let { archive.read(it) }, ImportedFormat.Epub)
        }

    // A book as one prose chapter for each chapter it has, each with its own body text, numbered from [firstNumber]. The cover goes with
    // the first chapter, where the cover pass looks. Nothing is left on disk if it fails.
    private fun importBook(
        item: Classified,
        seriesId: String,
        chapterIdBase: String,
        firstNumber: Double,
    ): ImportedBook {
        val name = item.file.name
        item.pageBook?.let { return importPictureBook(item, it, seriesId, chapterIdBase, firstNumber) }
        val book = readBook(item)
        val bookTitle = book.title ?: titleFromFileName(name)
        // A book with one chapter is that chapter: it keeps the book's own name.
        val single = book.chapters.size == 1
        val now = clock.now().toEpochMilliseconds()
        val made = ArrayList<String>()
        try {
            val chapters =
                book.chapters.mapIndexed { index, chapter ->
                    val id = "$chapterIdBase-${index + 1}"
                    made += id
                    val dir = files.prepareChapter(seriesId, id)
                    writeText(dir / BODY_FILE, chapter.text)
                    if (index == 0) book.cover?.let { writeBytes(dir / COVER_CANDIDATE, it) }
                    ImportedChapter(
                        id,
                        seriesId,
                        if (single) bookTitle else chapter.title,
                        firstNumber + index,
                        book.format,
                        null,
                        true,
                        chapter.text.length.toLong(),
                        name,
                        createdAtEpochMillis = now,
                    )
                }
            return ImportedBook(chapters, book.title, book.author, book.summary)
        } catch (failure: Exception) {
            for (id in made) files.deleteChapter(seriesId, id)
            throw failure
        }
    }

    // A picture book as one comic chapter for each chapter its contents give (one for the whole book when they give none), the
    // pages copied out of the archive in reading order under numbered names, as a CBZ's are. Nothing is left on disk if it fails.
    private fun importPictureBook(
        item: Classified,
        book: EpubPictureBook,
        seriesId: String,
        chapterIdBase: String,
        firstNumber: Double,
    ): ImportedBook {
        val name = item.file.name
        val archive = ZipArchive(fileSystem, item.file.path)
        val bookTitle = book.title ?: titleFromFileName(name)
        val parts =
            book.chapters.ifEmpty { listOf(EpubPictureChapter(bookTitle, 0)) }.let { chapters ->
                chapters.mapIndexed { index, chapter ->
                    chapter.title to book.pages.subList(chapter.firstPage, chapters.getOrNull(index + 1)?.firstPage ?: book.pages.size)
                }
            }
        val now = clock.now().toEpochMilliseconds()
        val made = ArrayList<String>()
        try {
            val chapters =
                parts.mapIndexed { index, (title, pages) ->
                    val id = "$chapterIdBase-${index + 1}"
                    made += id
                    val (written, bytes) = copyPictures(archive, pages, files.prepareChapter(seriesId, id))
                    ImportedChapter(
                        id,
                        seriesId,
                        title,
                        firstNumber + index,
                        ImportedFormat.Image,
                        written,
                        false,
                        bytes,
                        name,
                        createdAtEpochMillis = now,
                    )
                }
            return ImportedBook(chapters, book.title, book.author, book.summary)
        } catch (failure: Exception) {
            for (id in made) files.deleteChapter(seriesId, id)
            throw failure
        }
    }

    // The pictures of [pages] out of [archive] into [dir], in order under numbered names. A page the archive lacks is left out; a book
    // with none left is no book. Returns how many were written and their bytes.
    private fun copyPictures(
        archive: ZipArchive,
        pages: List<String>,
        dir: Path,
    ): Pair<Int, Long> {
        var written = 0
        var bytes = 0L
        for (page in pages) {
            val picture = archive.read(page) ?: continue
            written++
            bytes += picture.size
            writeBytes(dir / "${written.toString().padStart(PAGE_DIGITS, '0')}_${safeFileName(page.substringAfterLast('/'))}", picture)
        }
        if (written == 0) throw LocalImportException("This EPUB has no readable pictures.")
        return written to bytes
    }

    private fun writeText(
        path: Path,
        text: String,
    ) {
        fileSystem.write(path) { writeUtf8(text) }
    }

    private fun writeBytes(
        path: Path,
        bytes: ByteArray,
    ) {
        fileSystem.write(path) { write(bytes) }
    }

    private fun safeFileName(name: String): String = name.replace('/', '_').replace('\\', '_').ifEmpty { "page.jpg" }

    internal companion object {
        const val BODY_FILE = "body.txt"
        const val COVER_CANDIDATE = "cover_candidate.bin"
        const val PDF_SOURCE = "source.pdf"
        private const val PDF_ROOM_BYTES = 400L * 1024 * 1024
        private const val BYTES_PER_MB = 1024L * 1024
        const val HEAD_BYTES = 4096
        const val PAGE_DIGITS = 5

        /** A readable title from a file name: the extension off and runs of `_` and `-` as spaces. */
        fun titleFromFileName(name: String): String {
            val dot = name.lastIndexOf('.')
            val base = if (dot <= 0) name else name.substring(0, dot)
            return base.replace(Regex("[_\\-]+"), " ").trim()
        }
    }
}

/** Names for imported titles. */
public object LocalTitles {
    /**
     * A title for a pick of [fileNames]: the readable name of the only file, or what the names have in common (the volumes of one
     * series) with a trailing volume marker and number taken off. The first file's own name when they share nothing.
     */
    public fun suggest(fileNames: List<String>): String {
        val titles = NaturalSort.sorted(fileNames).map { titleFromFileName(it) }.filter { it.isNotEmpty() }
        if (titles.isEmpty()) return ""
        if (titles.size == 1) return titles.single()
        val shared = titles.reduce { a, b -> a.commonPrefixWith(b, ignoreCase = true) }
        val trimmed = shared.trim().replace(TRAILING_VOLUME, "").trim()
        return if (trimmed.length >= MIN_SHARED) trimmed else titles.first()
    }

    /** Whether [fileName] is an e-book (EPUB or a Kindle file) by its extension, for a question asked before any file has been read. */
    public fun isBookName(fileName: String): Boolean = fileName.lowercase().substringAfterLast('.', "") in BOOK_EXTENSIONS

    private val BOOK_EXTENSIONS = setOf("epub", "mobi", "azw", "azw3", "prc")
    private const val MIN_SHARED = 3
    private val TRAILING_VOLUME = Regex("""(?i)[\s(\[#-]*(?:v|vol|volume|ch|chapter|c|part|pt|book|bk)?\.?\s*\d*$""")
}

/** A file that cannot be imported, with the sentence to show. */
internal class LocalImportException(
    message: String,
) : Exception(message)

internal fun titleFromFileName(name: String): String = DefaultLocalImporter.titleFromFileName(name)
