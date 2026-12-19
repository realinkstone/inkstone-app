package moe.boundless.data.local

import moe.boundless.data.local.format.FormatDetection
import okio.FileSystem
import okio.IOException
import okio.Path

/** What a cover pass found. */
public enum class CoverOutcome {
    Created,
    AlreadyValid,
    Unavailable,
    Failed,
}

/**
 * Gives every imported title a cover, from the pictures it already has: a sidecar `cover` file a folder import found, then each
 * chapter in reading order (an EPUB's or MOBI's own cover, the page a comic's ComicInfo calls the front cover, a page named like a
 * cover, then the first pages). The first file that really is a picture wins and is copied as the title's `cover.<ext>`. Only a
 * missing or damaged cover is ever filled; a good one is never rewritten.
 */
public class LocalCovers internal constructor(
    private val fileSystem: FileSystem,
    private val files: LocalFiles,
    private val library: LocalLibrary,
    private val pdf: PdfRasterizer?,
) {
    /** Never throws. A cover found, or definitely not there, settles the title; a failure leaves it to try again next time. */
    public suspend fun ensure(seriesId: String): CoverOutcome {
        val series = library.series(seriesId) ?: return CoverOutcome.Unavailable
        try {
            val current = series.coverFile
            if (current != null && looksLikeImage(files.coverFile(seriesId, current))) {
                if (series.coverCheckVersion != VERSION) library.updateCover(seriesId, current, VERSION)
                return CoverOutcome.AlreadyValid
            }
            var failed = false
            var attempts = 0
            for (candidate in candidates(seriesId)) {
                if (attempts++ >= MAX_ATTEMPTS) break
                val head =
                    try {
                        fileSystem.read(candidate) { readByteArray(minOf(HEAD.toLong(), fileSystem.metadataOrNull(candidate)?.size ?: 0L)) }
                    } catch (_: IOException) {
                        failed = true
                        continue
                    }
                val extension = ImageSniff.extensionOf(head) ?: continue
                val name = "cover.$extension"
                val target = files.coverFile(seriesId, name)
                try {
                    fileSystem.createDirectories(files.seriesDir(seriesId))
                    fileSystem.delete(files.coverFile(seriesId, name), mustExist = false)
                    fileSystem.copy(candidate, target)
                } catch (_: IOException) {
                    failed = true
                    continue
                }
                library.updateCover(seriesId, name, VERSION)
                return CoverOutcome.Created
            }
            if (failed) return CoverOutcome.Failed
            library.updateCover(seriesId, null, VERSION)
            return CoverOutcome.Unavailable
        } catch (_: Exception) {
            return CoverOutcome.Failed
        }
    }

    /** The cover candidates of a title, best first. */
    private suspend fun candidates(seriesId: String): List<Path> {
        val found = ArrayList<Path>()
        val seriesDir = files.seriesDir(seriesId)
        if (fileSystem.exists(seriesDir)) {
            for (path in fileSystem.list(seriesDir)) if (path.name.startsWith(SIDECAR_PREFIX)) found += path
        }
        for (chapter in library.chapters(seriesId).take(MAX_CHAPTERS)) {
            val dir = files.chapterDir(seriesId, chapter.id)
            when (chapter.format) {
                ImportedFormat.Epub, ImportedFormat.Mobi -> {
                    dir.resolve(DefaultLocalImporter.COVER_CANDIDATE).takeIf { fileSystem.exists(it) }?.let {
                        found +=
                            it
                    }
                }

                ImportedFormat.Pdf -> {
                    pdfCover(dir, chapter)?.let { found += it }
                }

                ImportedFormat.Cbz, ImportedFormat.Cbr, ImportedFormat.Image -> {
                    found += comicCoverPages(dir)
                }

                ImportedFormat.Text -> {}
            }
        }
        return found
    }

    private suspend fun pdfCover(
        dir: Path,
        chapter: ImportedChapter,
    ): Path? {
        val rendered = dir / pageName(1)
        if (fileSystem.exists(rendered)) return rendered
        val source = dir / DefaultLocalImporter.PDF_SOURCE
        val rasterizer = pdf ?: return null
        if ((chapter.pageCount ?: 0) == 0 || !fileSystem.exists(source)) return null
        val bytes = rasterizer.renderPage(source, 1, COVER_PDF_DIMENSION) ?: return null
        fileSystem.write(rendered) { write(bytes) }
        return rendered
    }

    private fun comicCoverPages(dir: Path): List<Path> {
        val pages = files.pageFiles(dir)
        if (pages.isEmpty()) return emptyList()

        fun relative(file: Path) = file.relativeTo(dir).toString()

        fun depth(file: Path) = relative(file).count { it == '/' }
        val picks = ArrayList<Path>()
        val front =
            files
                .comicInfoFile(dir)
                ?.let { path ->
                    runCatching {
                        moe.boundless.data.local.format.ComicInfoReader
                            .read(fileSystem.read(path) { readByteArray() })
                    }.getOrNull()
                }?.frontCoverPageIndex
        if (front != null && front >= 0 && front < pages.size) picks += pages[front]
        picks +=
            pages
                .withIndex()
                .filter { isCoverName(it.value) }
                .sortedWith(compareBy({ depth(it.value) }, { it.index }))
                .map { it.value }
        picks += pages.take(MAX_PAGES)
        return picks.distinct().take(MAX_PAGES)
    }

    private fun isCoverName(file: Path): Boolean {
        val name = file.name.lowercase()
        val stem = if ('.' in name && name.substringBeforeLast('.').isNotEmpty()) name.substringBeforeLast('.') else name
        return COVER_NAME.containsMatchIn(stem) && !NOT_COVER_NAME.containsMatchIn(stem)
    }

    private fun looksLikeImage(path: Path): Boolean =
        try {
            val size = fileSystem.metadataOrNull(path)?.size ?: 0L
            size >= MIN_COVER_BYTES && ImageSniff.extensionOf(fileSystem.read(path) { readByteArray(HEAD.toLong()) }) != null
        } catch (_: IOException) {
            false
        }

    internal companion object {
        /** Bump to give every title with no cover one more pass. */
        const val VERSION = 1
        const val SIDECAR_PREFIX = "cover_sidecar."
        const val COVER_PDF_DIMENSION = 1200
        private const val MAX_ATTEMPTS = 8
        private const val MAX_CHAPTERS = 3
        private const val MAX_PAGES = 4
        private const val HEAD = 16
        private const val MIN_COVER_BYTES = 32L
        private val COVER_NAME = Regex("""(^|[^a-z])(front)?cover($|[^a-z])""")
        private val NOT_COVER_NAME = Regex("back|rear|spine|inside")

        fun pageName(number: Int): String = "page-${number.toString().padStart(4, '0')}.jpg"
    }
}
