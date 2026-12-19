package moe.boundless.data.backup.format

import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SavedRepo
import moe.boundless.core.model.backup.BackupCategory
import moe.boundless.core.model.backup.BackupHeader
import moe.boundless.core.model.backup.FlutterTime
import moe.boundless.core.model.backup.ImportedNumbers
import moe.boundless.core.model.backup.ReadMarkGroup
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.data.backup.container.BackupCipher
import moe.boundless.data.backup.container.ContainerErrors
import moe.boundless.data.backup.container.PlainContainer
import moe.boundless.data.backup.json.JsonWriter
import okio.BufferedSink
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath

/**
 * Writes a canonical payload (backup 3.2 and 5) as compact JSON through a gzip stream, in the key order of backup 5, one
 * record at a time from the sequences it is given, so an export holds one page and never the file. Each part is written
 * once and in this order: [header], [stores], [library], [categories], [history], [downloads], [readChapters],
 * [readNumbers], [extensionIds], [repos], [trackingLinks], [boundlessKmp]. A part left out is left out; `stores` is
 * written empty when a later part is. Foreign converters write through the same class.
 *
 * The bytes go to a temp file beside the target. [finish] ends the document, encrypts into a second temp file when a
 * password was given, and renames to the target, so the target is never a half written file. After a failure, or a
 * cancellation, call [abort] to remove the temp files. Every method returns a failure value for a full disk or a broken
 * order and never throws, except that a [kotlin.coroutines.cancellation.CancellationException] from a sequence passes.
 */
public class BackupWriter private constructor(
    private val fileSystem: FileSystem,
    private val target: Path,
    private val plainTemp: Path,
    private val sealedTemp: Path,
    private val cipher: BackupCipher?,
    private val password: String?,
    private val sink: BufferedSink,
) {
    private val json = JsonWriter(sink)
    private var lastStep = NOT_STARTED
    private var state = State.Open

    private enum class State { Open, Finished, Aborted }

    /** Starts the document: the version, `exportedAt` as UTC, and for a converted file its source and notes. Must be first. */
    public fun header(
        exportedAtEpochMillis: Long,
        importSource: String? = null,
        importNotes: List<String> = emptyList(),
    ): Outcome<Unit> =
        part(HEADER) {
            json.beginObject()
            json.name(PayloadKeys.VERSION)
            json.value(BackupHeader.FORMAT_VERSION)
            json.name(PayloadKeys.EXPORTED_AT)
            json.value(FlutterTime.format(exportedAtEpochMillis))
            if (importSource != null) {
                json.name(PayloadKeys.IMPORT_SOURCE)
                json.value(importSource)
            }
            if (importNotes.isNotEmpty()) {
                json.name(PayloadKeys.IMPORT_NOTES)
                json.beginArray()
                for (note in importNotes) json.value(note)
                json.endArray()
            }
        }

    /** The preference blobs by store key, each exactly as given. */
    public fun stores(stores: Map<String, JsonObject>): Outcome<Unit> =
        part(STORES) {
            json.name(PayloadKeys.STORES)
            json.beginObject()
            for ((key, blob) in stores) {
                json.name(key)
                json.element(blob)
            }
            json.endObject()
        }

    /** The titles, with their `linkedSources` as read. */
    public fun library(records: Sequence<BackupLibraryRecord>): Outcome<Unit> =
        array(LIBRARY, PayloadKeys.LIBRARY, records) { RecordWriters.library(json, it) }

    /** The shelves. */
    public fun categories(records: Sequence<BackupCategory>): Outcome<Unit> =
        array(CATEGORIES, PayloadKeys.CATEGORIES, records) { RecordWriters.category(json, it) }

    /** The history rows. A row with [BackupHistory.NO_CHAPTER_ID] is written with a null `chapterId`. */
    public fun history(records: Sequence<HistoryRecord>): Outcome<Unit> =
        array(HISTORY, PayloadKeys.HISTORY, records) { RecordWriters.history(json, it) }

    /** The completed downloads, metadata only. */
    public fun downloads(records: Sequence<BackupDownload>): Outcome<Unit> =
        array(DOWNLOADS, PayloadKeys.DOWNLOADS, records) { RecordWriters.download(json, it) }

    /** The chapters read of each title, as `readChapters`. */
    public fun readChapters(groups: Sequence<ReadMarkGroup>): Outcome<Unit> =
        objectOf(READ_CHAPTERS, PayloadKeys.READ_CHAPTERS, groups) { RecordWriters.readMarks(json, it) }

    /** The chapter numbers read of each title, in thousandths, as `readNumbers`. */
    public fun readNumbers(groups: Sequence<ImportedNumbers>): Outcome<Unit> =
        objectOf(READ_NUMBERS, PayloadKeys.READ_NUMBERS, groups) { RecordWriters.importedNumbers(json, it) }

    /** The ids of the installed sources. */
    public fun extensionIds(ids: Sequence<String>): Outcome<Unit> = array(EXTENSION_IDS, PayloadKeys.EXTENSION_IDS, ids) { json.value(it) }

    /** The saved repositories. */
    public fun repos(repos: Sequence<SavedRepo>): Outcome<Unit> = array(REPOS, PayloadKeys.REPOS, repos) { RecordWriters.repo(json, it) }

    /** The links from titles to tracker entries. */
    public fun trackingLinks(links: Sequence<TrackingLink>): Outcome<Unit> =
        array(TRACKING_LINKS, PayloadKeys.TRACKING_LINKS, links) { RecordWriters.trackingLink(json, it) }

    /** The Kotlin only object `{ format, historyBankedMs }`. Flutter ignores it. Last. */
    public fun boundlessKmp(historyBankedMs: Long): Outcome<Unit> =
        part(KMP) {
            json.name(PayloadKeys.BOUNDLESS_KMP)
            json.beginObject()
            json.name("format")
            json.value(BackupHeader.KMP_FORMAT)
            json.name("historyBankedMs")
            json.value(historyBankedMs)
            json.endObject()
        }

    /**
     * Ends the document, encrypts when a password was given and renames the result to the target. On failure every temp file
     * is gone. The writer can not be used afterwards.
     */
    public fun finish(): Outcome<Unit> {
        if (state != State.Open) return Outcome.Failure(AppError.InvalidInput(BackupMessages.CLOSED))
        if (lastStep < HEADER) {
            abort()
            return Outcome.Failure(AppError.InvalidInput(BackupMessages.NO_HEADER))
        }
        try {
            writeEmptyStoresIfMissing(KMP)
            json.endObject()
            sink.close()
        } catch (e: IOException) {
            abort()
            return Outcome.Failure(AppError.Storage(ContainerErrors.UNWRITABLE))
        }
        state = State.Finished
        val sealer = cipher
        val secret = password
        return if (sealer != null && secret != null) seal(sealer, secret) else move(plainTemp)
    }

    /** Stops without a file: closes the stream and deletes the temp files. Safe to call more than once, and after [finish]. */
    public fun abort() {
        if (state != State.Open) return
        state = State.Aborted
        try {
            sink.close()
        } catch (ignored: IOException) {
            // The file is being thrown away.
        }
        discard(plainTemp)
        discard(sealedTemp)
    }

    private fun <T> array(
        step: Int,
        key: String,
        records: Sequence<T>,
        write: (T) -> Unit,
    ): Outcome<Unit> =
        part(step) {
            json.name(key)
            json.beginArray()
            for (record in records) write(record)
            json.endArray()
        }

    private fun <T> objectOf(
        step: Int,
        key: String,
        records: Sequence<T>,
        write: (T) -> Unit,
    ): Outcome<Unit> =
        part(step) {
            json.name(key)
            json.beginObject()
            for (record in records) write(record)
            json.endObject()
        }

    private fun part(
        step: Int,
        write: () -> Unit,
    ): Outcome<Unit> {
        if (state != State.Open) return Outcome.Failure(AppError.InvalidInput(BackupMessages.CLOSED))
        if (step != HEADER && lastStep < HEADER) return Outcome.Failure(AppError.InvalidInput(BackupMessages.NO_HEADER))
        if (step <= lastStep) return Outcome.Failure(AppError.InvalidInput(BackupMessages.OUT_OF_ORDER))
        return try {
            writeEmptyStoresIfMissing(step)
            write()
            lastStep = step
            Outcome.Success(Unit)
        } catch (e: IOException) {
            abort()
            Outcome.Failure(AppError.Storage(ContainerErrors.UNWRITABLE))
        }
    }

    // `stores` is always in a Flutter file, so a part written after the place it belongs in brings an empty one.
    private fun writeEmptyStoresIfMissing(nextStep: Int) {
        if (nextStep > STORES && lastStep < STORES) {
            json.name(PayloadKeys.STORES)
            json.beginObject()
            json.endObject()
            lastStep = STORES
        }
    }

    private fun seal(
        sealer: BackupCipher,
        secret: String,
    ): Outcome<Unit> {
        val sealed = sealer.seal(plainTemp, sealedTemp, secret)
        discard(plainTemp)
        if (sealed is Outcome.Failure) {
            discard(sealedTemp)
            return sealed
        }
        return move(sealedTemp)
    }

    private fun move(from: Path): Outcome<Unit> =
        try {
            fileSystem.atomicMove(from, target)
            Outcome.Success(Unit)
        } catch (e: IOException) {
            discard(from)
            Outcome.Failure(AppError.Storage(ContainerErrors.UNWRITABLE))
        }

    private fun discard(path: Path) {
        try {
            fileSystem.delete(path, mustExist = false)
        } catch (ignored: IOException) {
            // A leftover temp file is swept at the next start.
        }
    }

    /** Where a writer starts. */
    public companion object {
        private const val NOT_STARTED = -1
        private const val HEADER = 0
        private const val STORES = 1
        private const val LIBRARY = 2
        private const val CATEGORIES = 3
        private const val HISTORY = 4
        private const val DOWNLOADS = 5
        private const val READ_CHAPTERS = 6
        private const val READ_NUMBERS = 7
        private const val EXTENSION_IDS = 8
        private const val REPOS = 9
        private const val TRACKING_LINKS = 10
        private const val KMP = 11

        /**
         * Opens a writer whose finished file will be [target]. With a [password] the file is sealed by [cipher] (the same
         * container the Flutter app writes); a password needs a cipher and may not be empty. Temp files are written beside
         * [target] and replaced into it by [BackupWriter.finish].
         */
        public fun create(
            target: Path,
            cipher: BackupCipher?,
            password: String?,
        ): Outcome<BackupWriter> {
            if (password != null && cipher == null) return Outcome.Failure(AppError.InvalidInput(BackupMessages.NO_CIPHER))
            if (password != null && password.isEmpty()) return Outcome.Failure(AppError.InvalidInput(ContainerErrors.NO_PASSWORD))
            val fileSystem = FileSystem.SYSTEM
            val plainTemp = sibling(target, ".part")
            val sealedTemp = sibling(target, ".sealing")
            return try {
                target.parent?.let { fileSystem.createDirectories(it) }
                fileSystem.delete(plainTemp, mustExist = false)
                fileSystem.delete(sealedTemp, mustExist = false)
                val sink =
                    when (val opened = PlainContainer(fileSystem).create(plainTemp)) {
                        is Outcome.Failure -> return opened
                        is Outcome.Success -> opened.value
                    }
                Outcome.Success(BackupWriter(fileSystem, target, plainTemp, sealedTemp, cipher, password, sink))
            } catch (e: IOException) {
                Outcome.Failure(AppError.Storage(ContainerErrors.UNWRITABLE))
            }
        }

        private fun sibling(
            target: Path,
            suffix: String,
        ): Path = target.parent?.resolve(target.name + suffix) ?: (target.name + suffix).toPath()
    }
}
