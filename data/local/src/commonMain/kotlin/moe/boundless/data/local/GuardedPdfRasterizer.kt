package moe.boundless.data.local

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.core.common.Breadcrumbs
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import okio.FileHandle
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import kotlin.random.Random

/**
 * Keeps one PDF from ending the app again and again. A PDF library can crash the whole process in native code (a huge or damaged file),
 * which no catch can stop and which leaves no line in any log. So every call into [inner] first writes a small marker file naming the
 * PDF and removes it when the call returns. A marker left by an earlier run of the app means that run died inside the call: from then
 * on that PDF is refused (a page count of null, pages that fail) and the Error Log says which file it was, so the app keeps starting and
 * every other file keeps opening. Trying the chapter again ([forgive]) lifts the refusal. Every PDF the reader draws goes through here:
 * the import, the cover, the pages, and the books a source hands over.
 */
public class GuardedPdfRasterizer(
    private val inner: PdfRasterizer,
    private val stateDir: Path,
    private val errorLog: ErrorLog,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val token: String = Random.nextLong().toULong().toString(HEX),
) : PdfRasterizer {
    private val gate = Mutex()
    private var loaded = false
    private val refused = LinkedHashSet<String>()
    private var calls = 0
    private val damaged = HashSet<String>()

    override suspend fun pageCount(file: Path): Int? = guarded(file, "page count", null) { inner.pageCount(file) }

    // A file that cannot be a whole PDF is never handed to the renderer, which can end the app on one.
    private suspend fun isUsable(file: Path): Boolean {
        val reason = damage(file) ?: return true
        val first =
            gate.withLock {
                load()
                damaged.add(file.toString())
            }
        if (first) {
            errorLog.record("The PDF ${file.parent?.name}/${file.name} looks damaged ($reason), so it is not opened.", LogLevel.Error)
        }
        return false
    }

    /** Why [file] cannot be a whole PDF, or null: it needs the PDF header near the start and a trailer (`startxref` or `%%EOF`) near the end. */
    private fun damage(file: Path): String? =
        try {
            val handle = fileSystem.openReadOnly(file)
            try {
                inspect(handle)
            } finally {
                handle.close()
            }
        } catch (_: IOException) {
            // Unreadable here: the renderer reports it as it always did.
            null
        }

    private fun inspect(handle: FileHandle): String? {
        val size = handle.size()
        if (size < MIN_PDF_BYTES) return "only $size bytes"
        val head = ByteArray(HEAD_BYTES.toInt().coerceAtMost(size.toInt()))
        handle.read(0L, head, 0, head.size)
        if (!head.decodeToString().contains("%PDF-")) return "no PDF header"
        val tailSize = TAIL_BYTES.coerceAtMost(size).toInt()
        val tail = ByteArray(tailSize)
        handle.read(size - tailSize, tail, 0, tailSize)
        val end = tail.decodeToString()
        return if (!end.contains("startxref") && !end.contains("%%EOF")) "cut short, no end of file" else null
    }

    override suspend fun renderPage(
        file: Path,
        pageNumber: Int,
        maxDimension: Int,
    ): ByteArray? = guarded(file, "page $pageNumber", null) { inner.renderPage(file, pageNumber, maxDimension) }

    override suspend fun renderPages(
        file: Path,
        first: Int,
        last: Int,
        maxDimension: Int,
        accept: suspend (page: Int, jpeg: ByteArray?) -> Boolean,
    ) {
        if (isRefused(file) || !isUsable(file)) {
            // Every page fails at once; the caller stops after a few failures in a row.
            for (number in first..last) if (!accept(number, null)) return
            return
        }
        val marker = enter(file, "pages $first to $last")
        try {
            inner.renderPages(file, first, last, maxDimension, accept)
        } finally {
            leave(marker)
        }
    }

    override fun freeBytes(file: Path): Long? = inner.freeBytes(file)

    override suspend fun forgive(file: Path) {
        gate.withLock {
            load()
            if (refused.remove(file.toString())) save()
        }
        inner.forgive(file)
    }

    private suspend fun <T> guarded(
        file: Path,
        what: String,
        whenRefused: T,
        call: suspend () -> T,
    ): T {
        if (isRefused(file) || !isUsable(file)) return whenRefused
        val marker = enter(file, what)
        try {
            return call()
        } finally {
            leave(marker)
        }
    }

    private suspend fun isRefused(file: Path): Boolean =
        gate.withLock {
            load()
            file.toString() in refused
        }

    private suspend fun enter(
        file: Path,
        what: String,
    ): Path? =
        gate.withLock {
            load()
            Breadcrumbs.note(
                "PDF $what: ${file.parent?.name}/${file.name} (${(fileSystem.metadataOrNull(file)?.size ?: 0L) / BYTES_PER_MB} MB)",
            )
            calls += 1
            val marker = stateDir / "$CALL_PREFIX$token-$calls"
            try {
                fileSystem.createDirectories(stateDir)
                fileSystem.write(marker) { writeUtf8(file.toString()) }
                marker
            } catch (_: IOException) {
                null
            }
        }

    private fun leave(marker: Path?) {
        if (marker != null) {
            try {
                fileSystem.delete(marker, mustExist = false)
            } catch (_: IOException) {
                // A marker that stays would refuse a good file at the next start; nothing more can be done here.
            }
        }
    }

    /** Reads the refused list and turns the markers of runs that died into refusals. Under [gate]. */
    private fun load() {
        if (loaded) return
        loaded = true
        try {
            if (!fileSystem.exists(stateDir)) return
            val list = stateDir / REFUSED_FILE
            if (fileSystem.exists(list)) {
                fileSystem.read(list) { readUtf8() }.lineSequence().filter { it.isNotBlank() && fileSystem.exists(it.toPath()) }.forEach {
                    refused +=
                        it
                }
            }
            var added = false
            for (marker in fileSystem.list(stateDir)) {
                if (!marker.name.startsWith(CALL_PREFIX) || marker.name.startsWith("$CALL_PREFIX$token-")) continue
                val path = runCatching { fileSystem.read(marker) { readUtf8() } }.getOrNull()
                runCatching { fileSystem.delete(marker, mustExist = false) }
                if (!path.isNullOrBlank() && fileSystem.exists(path.toPath()) && refused.add(path)) {
                    added = true
                    errorLog.record(
                        "The app was stopped while it read the PDF ${path.toPath().let { "${it.parent?.name}/${it.name}" }}. " +
                            "That PDF is skipped from now on; the other files are not affected. Open the chapter again to try it once more.",
                        LogLevel.Error,
                    )
                }
            }
            if (added) save()
        } catch (_: IOException) {
            // With no state folder there is nothing to guard against.
        }
    }

    private fun save() {
        try {
            fileSystem.createDirectories(stateDir)
            fileSystem.write(stateDir / REFUSED_FILE) { writeUtf8(refused.joinToString("\n")) }
        } catch (_: IOException) {
            // The refusal still holds for this run.
        }
    }

    private companion object {
        const val CALL_PREFIX = "call-"
        const val REFUSED_FILE = "refused.txt"
        const val HEX = 16
        const val BYTES_PER_MB = 1024L * 1024
        const val MIN_PDF_BYTES = 32L
        const val HEAD_BYTES = 1024L
        const val TAIL_BYTES = 8192L
    }
}
