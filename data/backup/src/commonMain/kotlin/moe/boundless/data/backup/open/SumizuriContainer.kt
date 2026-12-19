package moe.boundless.data.backup.open

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import okio.FileSystem
import okio.IOException
import okio.Inflater
import okio.InflaterSource
import okio.Path
import okio.Source
import okio.buffer
import okio.use

/**
 * Sumizuri's packed backup: the bytes `SUMIZURI`, a version, a compression flag (0 none, 1 zlib deflate) and an encryption
 * flag, then the backup JSON. Unpacked here so the rest of the opener sees plain JSON. A locked one (AES-GCM with a password
 * stretched by PBKDF2) is refused with a word on how to make one Inkstone reads.
 */
internal object SumizuriContainer {
    private val MAGIC = "SUMIZURI".encodeToByteArray()
    private const val VERSION = 1

    const val LOCKED: String = "This Sumizuri backup is locked with a password. Make one without a password in Sumizuri and restore that."
    const val NEWER: String = "This Sumizuri backup was made by a newer Sumizuri than Inkstone knows."
    const val DAMAGED: String = "This Sumizuri backup is damaged."

    /** The unpacked file when [file] is a packed Sumizuri backup, null when it is anything else. */
    fun unpackIfPacked(
        fileSystem: FileSystem,
        file: Path,
        target: () -> Path,
    ): Outcome<Path?> {
        val head =
            fileSystem.source(file).buffer().use { s ->
                s.peek().let { p ->
                    if (p.request(MAGIC.size + 3L)) {
                        p.readByteArray(MAGIC.size + 3L)
                    } else {
                        ByteArray(0)
                    }
                }
            }
        if (head.size < MAGIC.size + 3 || !head.copyOf(MAGIC.size).contentEquals(MAGIC)) return Outcome.Success(null)
        val version = head[MAGIC.size].toInt()
        val compression = head[MAGIC.size + 1].toInt()
        val encryption = head[MAGIC.size + 2].toInt()
        if (version > VERSION || compression !in 0..1) return Outcome.Failure(AppError.InvalidInput(NEWER))
        if (encryption != 0) return Outcome.Failure(AppError.InvalidInput(LOCKED))
        val out = target()
        return try {
            fileSystem.source(file).buffer().use { input ->
                input.skip(MAGIC.size + 3L)
                val body: Source = if (compression == 1) InflaterSource(input, Inflater(false)) else input
                fileSystem.sink(out).buffer().use { sink -> body.buffer().use { sink.writeAll(it) } }
            }
            Outcome.Success(out)
        } catch (e: IOException) {
            Outcome.Failure(AppError.InvalidInput(DAMAGED))
        }
    }
}
