package moe.boundless.core.diagnostics

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moe.boundless.core.common.BreadcrumbSink
import okio.FileSystem
import okio.Path
import okio.buffer
import kotlin.time.Clock

/** One line of the trail: when, and what. */
public data class Breadcrumb(
    val epochMillis: Long,
    val text: String,
)

/**
 * The trail of [moe.boundless.core.common.Breadcrumbs] in a file: a line is appended and closed at once, so it reaches the system
 * before the next instruction runs and survives the process being killed. Two files rotate, so the trail is the last few hundred
 * steps and never grows.
 */
public class FileBreadcrumbs(
    private val fileSystem: FileSystem,
    private val file: Path,
    private val clock: Clock,
) : BreadcrumbSink {
    private val lock = Mutex()
    private val older: Path = file.parent?.resolve(file.name + ".old") ?: file

    override fun note(text: String) {
        val line = clock.now().toEpochMilliseconds().toString() + "\t" + text.replace('\n', ' ').replace('\t', ' ').take(MAX_LINE) + "\n"
        runBlocking {
            lock.withLock {
                try {
                    fileSystem.createDirectories(file.parent ?: return@withLock)
                    if ((fileSystem.metadataOrNull(file)?.size ?: 0L) > ROTATE_AT) {
                        fileSystem.delete(older, mustExist = false)
                        fileSystem.atomicMove(file, older)
                    }
                    val sink = fileSystem.appendingSink(file).buffer()
                    try {
                        sink.writeUtf8(line)
                    } finally {
                        sink.close()
                    }
                } catch (_: Exception) {
                    // See Breadcrumbs: the trail never stops the work.
                }
            }
        }
    }

    /** The notes made at or after [sinceEpochMillis], oldest first, at most the last [limit]. */
    public fun since(
        sinceEpochMillis: Long,
        limit: Int = DEFAULT_LIMIT,
    ): List<Breadcrumb> = (read(older) + read(file)).filter { it.epochMillis >= sinceEpochMillis }.takeLast(limit)

    private fun read(path: Path): List<Breadcrumb> =
        try {
            if (!fileSystem.exists(path)) {
                emptyList()
            } else {
                fileSystem
                    .read(path) { readUtf8() }
                    .lineSequence()
                    .mapNotNull { line ->
                        val tab = line.indexOf('\t')
                        val at = if (tab > 0) line.substring(0, tab).toLongOrNull() else null
                        if (at == null) null else Breadcrumb(at, line.substring(tab + 1))
                    }.toList()
            }
        } catch (_: Exception) {
            emptyList()
        }

    private companion object {
        const val MAX_LINE = 240
        const val ROTATE_AT = 48L * 1024
        const val DEFAULT_LIMIT = 20
    }
}
