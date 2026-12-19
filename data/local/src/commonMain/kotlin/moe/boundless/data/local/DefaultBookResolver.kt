package moe.boundless.data.local

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Breadcrumbs
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.BookFile
import moe.boundless.core.model.ChapterContent
import moe.boundless.core.model.ServerSourceIds
import moe.boundless.core.model.text.NaturalSort
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.data.local.format.DetectedFormat
import moe.boundless.data.local.format.EpubException
import moe.boundless.data.local.format.EpubReader
import moe.boundless.data.local.format.FormatDetection
import moe.boundless.data.local.format.MobiException
import moe.boundless.data.local.format.MobiReader
import moe.boundless.data.local.format.ZipKind
import moe.boundless.data.sources.runtime.BookResolver
import moe.boundless.data.sources.runtime.ServerAuth
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.IOException
import okio.Path
import kotlin.time.Clock

/**
 * Opens the book file a source's chapter is, with the readers the Local Files import already has: an EPUB or a MOBI becomes the text
 * of one novel chapter, a PDF becomes its pages drawn as pictures (the first time, each page is kept on disk, so the file on disk is
 * the cache). Nothing goes into the Local Files library: the result belongs to the source's chapter.
 *
 * A book is kept under [root] by the chapter it belongs to, not by its address, because a download address can carry a session that
 * expires. A chapter that was read before is answered from disk without asking the network again. Folders nobody has opened for
 * [KEEP_DAYS] days are deleted the next time any book is opened; the system may also clear the folder, which only costs a download.
 */
internal class DefaultBookResolver(
    private val fileSystem: FileSystem,
    private val transport: HttpTransport,
    private val root: Path,
    private val pdf: PdfRasterizer?,
    private val clock: Clock,
    private val dispatchers: DispatcherProvider,
    private val errorLog: ErrorLog,
    private val servers: ServerAuth = ServerAuth.None,
) : BookResolver {
    private val gate = Mutex()
    private val locks = HashMap<String, Mutex>()

    override suspend fun resolve(
        sourceId: String,
        mangaId: String,
        chapterId: String,
        book: BookFile,
    ): Outcome<ChapterContent> {
        val key = "$sourceId\n$mangaId\n$chapterId".encodeUtf8().sha256().hex().take(KEY_LENGTH)
        val lock = gate.withLock { locks.getOrPut(key) { Mutex() } }
        return lock.withLock {
            try {
                open(sourceId, key, book)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: BookException) {
                Outcome.Failure(AppError.Source(failure.message ?: UNREADABLE))
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                errorLog.record("A book could not be opened: ${failure.message ?: failure::class.simpleName}", LogLevel.Warning, sourceId)
                Outcome.Failure(AppError.Source(UNREADABLE))
            }
        }
    }

    private suspend fun open(
        sourceId: String,
        key: String,
        book: BookFile,
    ): Outcome<ChapterContent> {
        val dir = root / key
        val kept = withContext(dispatchers.io) { readKept(dir) }
        if (kept != null) return Outcome.Success(kept)

        val bytes =
            when (val answer = download(sourceId, book)) {
                is Outcome.Failure -> return answer
                is Outcome.Success -> answer.value
            }
        return withContext(dispatchers.io) {
            prune(dir)
            fileSystem.deleteRecursively(dir)
            fileSystem.createDirectories(dir)
            val file = dir / BOOK_FILE
            fileSystem.write(file) { write(bytes) }
            val content = read(file, dir, bytes)
            // The file itself is only the way to the text or the pictures; a PDF keeps it until its pages are drawn, which they now are.
            fileSystem.delete(file)
            writeMark(dir, content)
            Outcome.Success(content)
        }.also { errorLog.record("Opened a book of $sourceId (${bytes.size / BYTES_PER_KB} KB).", LogLevel.Info, sourceId) }
    }

    private suspend fun download(
        sourceId: String,
        book: BookFile,
    ): Outcome<ByteArray> {
        val headers = LinkedHashMap<String, String>()
        book.headers?.forEach { (name, value) -> if (value.isNotBlank()) headers[name] = value }
        // A reader's own server: its login is added here, at fetch time, for its own origin only, and over its own transport.
        var wire = transport
        var address = book.url
        if (ServerSourceIds.isServer(sourceId)) {
            val own = servers.transportFor(sourceId)
            val login = servers.headersFor(sourceId, book.url)
            if (own == null || login == null) {
                return Outcome.Failure(AppError.Blocked("This book is not on your server, so it was not opened."))
            }
            wire = own
            headers.putAll(login)
            address = servers.urlFor(sourceId, book.url)
        }
        if (headers.keys.none { it.equals("User-Agent", ignoreCase = true) }) headers["User-Agent"] = USER_AGENT
        // The transport reads the body as it comes and stops one byte past the limit, so a huge file never sits in memory.
        val request =
            TransportRequest(
                method = "GET",
                url = address,
                headers = headers,
                timeoutMillis = DOWNLOAD_TIMEOUT_MILLIS,
                maxBodyBytes = MAX_BOOK_BYTES.toLong() + 1,
            )
        return when (val answer = wire.execute(request)) {
            is Outcome.Failure -> {
                if (answer.error is AppError.Network && answer.error.message == TRANSPORT_TOO_LARGE) tooLarge() else answer
            }

            is Outcome.Success -> {
                val response = answer.value
                when {
                    response.status !in 200..299 -> {
                        Outcome.Failure(AppError.Http(response.status, "The book could not be downloaded (HTTP ${response.status})."))
                    }

                    response.body.isEmpty() -> {
                        Outcome.Failure(AppError.Parse("The book download came back empty."))
                    }

                    response.body.size > MAX_BOOK_BYTES -> {
                        tooLarge()
                    }

                    else -> {
                        Outcome.Success(response.body)
                    }
                }
            }
        }
    }

    private fun tooLarge(): Outcome<ByteArray> =
        Outcome.Failure(
            AppError.InvalidInput("This book is larger than ${MAX_BOOK_BYTES / BYTES_PER_MB} MB, which is too big to open here."),
        )

    /** Reads the downloaded [bytes], saved at [file], into the content the reader opens, and keeps what it needs under [dir]. */
    private suspend fun read(
        file: Path,
        dir: Path,
        bytes: ByteArray,
    ): ChapterContent {
        val head = bytes.copyOf(minOf(bytes.size, HEAD_BYTES))
        return when (FormatDetection.detect(head, "book")) {
            DetectedFormat.Zip -> {
                readEpub(file, dir)
            }

            DetectedFormat.Mobi -> {
                readMobi(bytes, dir)
            }

            DetectedFormat.Pdf -> {
                readPdf(file, dir)
            }

            DetectedFormat.Text, DetectedFormat.Image, DetectedFormat.Rar, DetectedFormat.Unknown -> {
                throw BookException("This file is not an EPUB, MOBI or PDF book, so it cannot be opened here.")
            }
        }
    }

    private fun readEpub(
        file: Path,
        dir: Path,
    ): ChapterContent {
        val archive = ZipArchive(fileSystem, file)
        if (FormatDetection.zipKind(archive.names()) != ZipKind.Epub) return readComicArchive(archive, dir)
        val book =
            try {
                EpubReader.read(archive)
            } catch (failure: EpubException) {
                throw BookException(failure.message ?: UNREADABLE)
            }
        if (book.chapters.isEmpty()) {
            // A book made only of pictures (manga, a picture book) is read as pages, as the Local Files import does.
            val pictures =
                runCatching { EpubReader.pictures(archive) }.getOrNull() ?: throw BookException("This EPUB has no readable text.")
            return readPictures(archive, pictures.pages, dir)
        }
        val body = book.joinedText()
        fileSystem.write(dir / BODY_FILE) { writeUtf8(body) }
        return ChapterContent(pages = emptyList(), headers = null, text = body)
    }

    /** A comic archive (CBZ): its pictures in natural name order are the pages, kept as an EPUB of pictures is. */
    private fun readComicArchive(
        archive: ZipArchive,
        dir: Path,
    ): ChapterContent {
        val names = archive.names().filter { !it.substringAfterLast('/').startsWith(".") && FormatDetection.hasImageExtension(it) }
        if (names.isEmpty()) throw BookException("This archive has no pictures to read.")
        return readPictures(archive, NaturalSort.sorted(names), dir)
    }

    /** Writes the picture pages of an EPUB into [dir] under the page names the reader looks for, in reading order. */
    private fun readPictures(
        archive: ZipArchive,
        pages: List<String>,
        dir: Path,
    ): ChapterContent {
        if (pages.size > MAX_PDF_PAGES) {
            throw BookException("This EPUB has ${pages.size} pictures, more than the $MAX_PDF_PAGES that can be opened here.")
        }
        val urls = ArrayList<String>(pages.size)
        for (name in pages) {
            val picture = archive.read(name) ?: continue
            val extension = ImageSniff.extensionOf(picture.copyOf(minOf(picture.size, HEAD_BYTES))) ?: continue
            val target = dir / "page-${(urls.size + 1).toString().padStart(PAGE_DIGITS, '0')}.$extension"
            fileSystem.write(target) { write(picture) }
            urls += LocalFiles.fileUrl(target)
        }
        if (urls.isEmpty()) throw BookException("This EPUB has no readable pictures.")
        return ChapterContent(pages = urls, headers = null, text = null)
    }

    private fun readMobi(
        bytes: ByteArray,
        dir: Path,
    ): ChapterContent {
        val book =
            try {
                MobiReader.read(bytes)
            } catch (failure: MobiException) {
                throw BookException(failure.message ?: UNREADABLE)
            }
        if (book.text.isBlank()) throw BookException("This book has no readable text.")
        fileSystem.write(dir / BODY_FILE) { writeUtf8(book.text) }
        return ChapterContent(pages = emptyList(), headers = null, text = book.text)
    }

    private suspend fun readPdf(
        file: Path,
        dir: Path,
    ): ChapterContent {
        val rasterizer = pdf ?: throw BookException("This device cannot open PDF books yet.")
        Breadcrumbs.note("Open book from a source: PDF ${file.name} (${(fileSystem.metadataOrNull(file)?.size ?: 0L) / (1024 * 1024)} MB)")
        val count =
            rasterizer.pageCount(file) ?: throw BookException("This PDF cannot be opened (it is damaged or protected by a password).")
        if (count <= 0) throw BookException("This PDF has no pages.")
        if (count > MAX_PDF_PAGES) throw BookException("This PDF has $count pages, more than the $MAX_PDF_PAGES that can be opened here.")
        val urls = ArrayList<String>(count)
        for (number in 1..count) {
            val target = dir / LocalCovers.pageName(number)
            val jpeg = rasterizer.renderPage(file, number, PAGE_DIMENSION) ?: continue
            fileSystem.write(target) { write(jpeg) }
            urls += LocalFiles.fileUrl(target)
        }
        if (urls.isEmpty()) throw BookException("No page of this PDF could be drawn.")
        return ChapterContent(pages = urls, headers = null, text = null)
    }

    private fun writeMark(
        dir: Path,
        content: ChapterContent,
    ) {
        fileSystem.write(dir / DONE_FILE) { writeUtf8(if (content.text != null) TEXT_MARK else "$PAGES_MARK${content.pages.size}") }
    }

    /** What a finished read left under [dir], or null when there is none (or part of it was cleared). Touches the folder so it counts as used. */
    private fun readKept(dir: Path): ChapterContent? {
        val mark = dir / DONE_FILE
        if (!fileSystem.exists(mark)) return null
        return try {
            val said = fileSystem.read(mark) { readUtf8() }
            val content =
                if (said == TEXT_MARK) {
                    val body = dir / BODY_FILE
                    if (fileSystem.exists(body)) ChapterContent(emptyList(), null, fileSystem.read(body) { readUtf8() }) else null
                } else if (said.startsWith(PAGES_MARK)) {
                    val pages = fileSystem.list(dir).filter { it.name.startsWith("page-") }.sortedBy { it.name }
                    if (pages.size >= (said.removePrefix(PAGES_MARK).toIntOrNull() ?: Int.MAX_VALUE)) {
                        ChapterContent(pages.map { LocalFiles.fileUrl(it) }, null, null)
                    } else {
                        null
                    }
                } else {
                    null
                }
            if (content != null) fileSystem.write(mark) { writeUtf8(said) }
            content
        } catch (_: IOException) {
            null
        }
    }

    /** Deletes the book folders nobody opened for [KEEP_DAYS] days, leaving [keep] alone. */
    private fun prune(keep: Path) {
        if (!fileSystem.exists(root)) return
        val oldest = clock.now().toEpochMilliseconds() - KEEP_DAYS * MILLIS_PER_DAY
        try {
            for (folder in fileSystem.list(root)) {
                if (folder == keep) continue
                val touched =
                    fileSystem.metadataOrNull(folder / DONE_FILE)?.lastModifiedAtMillis
                        ?: fileSystem.metadataOrNull(folder)?.lastModifiedAtMillis
                if (touched != null && touched < oldest) fileSystem.deleteRecursively(folder)
            }
        } catch (_: IOException) {
            // A folder that cannot be cleaned now is cleaned the next time.
        }
    }

    /** A book that cannot be opened, with the sentence to show. */
    private class BookException(
        message: String,
    ) : Exception(message)

    private companion object {
        const val BOOK_FILE = "book.bin"
        const val BODY_FILE = "body.txt"
        const val DONE_FILE = "done.txt"
        const val TEXT_MARK = "text"
        const val PAGES_MARK = "pages:"
        const val KEY_LENGTH = 32
        const val HEAD_BYTES = 128
        const val PAGE_DIGITS = 5
        const val PAGE_DIMENSION = 1800
        const val MAX_PDF_PAGES = 1500
        const val MAX_BOOK_BYTES = 150 * 1024 * 1024
        const val BYTES_PER_KB = 1024
        const val BYTES_PER_MB = 1024 * 1024
        const val DOWNLOAD_TIMEOUT_MILLIS = 300_000L
        const val KEEP_DAYS = 14L
        const val MILLIS_PER_DAY = 24L * 60 * 60 * 1000
        const val UNREADABLE = "The book could not be opened."
        const val TRANSPORT_TOO_LARGE = "The response is too large."
        const val USER_AGENT =
            "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"
    }
}
