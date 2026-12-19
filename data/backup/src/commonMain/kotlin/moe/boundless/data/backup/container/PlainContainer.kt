package moe.boundless.data.backup.container

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import okio.Buffer
import okio.BufferedSink
import okio.BufferedSource
import okio.FileSystem
import okio.GzipSink
import okio.GzipSource
import okio.IOException
import okio.Path
import okio.buffer
import okio.use
import kotlin.coroutines.cancellation.CancellationException

/**
 * The unencrypted container: a gzip file, or a legacy plain JSON file written before the gzip layer existed. Reading
 * inflates through [GzipSource] and writing deflates through [GzipSink], both as streams, so no whole payload is held.
 * The expanded size is capped at [maxExpandedBytes].
 */
internal class PlainContainer(
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val maxExpandedBytes: Long = ContainerLimits.MAX_EXPANDED_BYTES,
) {
    /**
     * Opens [file] as its inflated bytes. Gzip is inflated; anything else passes through unchanged, so a legacy JSON file
     * and a Mihon backup already inflated read the same way. Reading past the cap, or into damaged gzip data, throws an
     * [IOException]; [ContainerErrors.of] turns it into the error to show.
     */
    fun open(file: Path): Outcome<BufferedSource> =
        try {
            val metadata = fileSystem.metadataOrNull(file)
            if (metadata == null || metadata.isDirectory) {
                Outcome.Failure(AppError.NotFound(ContainerErrors.UNREADABLE))
            } else {
                wrap(fileSystem.source(file).buffer(), metadata.size)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Outcome.Failure(AppError.Storage(ContainerErrors.UNREADABLE))
        }

    /** Opens [target] for writing the payload, which is deflated on its way. Closing the sink finishes the gzip stream. */
    fun create(target: Path): Outcome<BufferedSink> =
        try {
            Outcome.Success(GzipSink(fileSystem.sink(target)).buffer())
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Outcome.Failure(AppError.Storage(ContainerErrors.UNWRITABLE))
        }

    /** Writes the inflated bytes of [file] to [target], deleting [target] on any failure, including a gzip bomb. */
    fun inflateTo(
        file: Path,
        target: Path,
    ): Outcome<Unit> {
        val source =
            when (val opened = open(file)) {
                is Outcome.Failure -> return opened
                is Outcome.Success -> opened.value
            }
        val failure =
            try {
                source.use { input -> fileSystem.sink(target).buffer().use { output -> copy(input, output) } }
            } catch (e: CancellationException) {
                discard(target)
                throw e
            } catch (e: IOException) {
                AppError.Storage(ContainerErrors.UNWRITABLE)
            }
        if (failure != null) discard(target)
        return if (failure == null) Outcome.Success(Unit) else Outcome.Failure(failure)
    }

    // Reading and writing are told apart because a bomb or damaged gzip data is the file's fault and a full disk is not.
    private fun copy(
        input: BufferedSource,
        output: BufferedSink,
    ): AppError? {
        val chunk = Buffer()
        while (true) {
            val read =
                try {
                    input.read(chunk, CHUNK_BYTES)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    return ContainerErrors.of(e)
                }
            if (read == -1L) return null
            output.write(chunk, read)
        }
    }

    private fun wrap(
        raw: BufferedSource,
        size: Long?,
    ): Outcome<BufferedSource> {
        val gzip =
            try {
                ContainerSniffer.sniff(raw) == ContainerKind.Gzip
            } catch (e: Throwable) {
                raw.close()
                throw e
            }
        // A plain file cannot inflate, so its size says everything up front.
        if (!gzip && size != null && size > maxExpandedBytes) {
            raw.close()
            return Outcome.Failure(AppError.InvalidInput(ContainerErrors.TOO_LARGE))
        }
        return Outcome.Success(CappedSource(if (gzip) GzipSource(raw) else raw, maxExpandedBytes).buffer())
    }

    private fun discard(target: Path) {
        try {
            fileSystem.delete(target, mustExist = false)
        } catch (ignored: IOException) {
            // A leftover temp file is swept by the caller; there is nothing more to do here.
        }
    }

    private companion object {
        const val CHUNK_BYTES: Long = 8192
    }
}
