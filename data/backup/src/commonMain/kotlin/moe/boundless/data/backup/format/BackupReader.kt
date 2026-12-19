package moe.boundless.data.backup.format

import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.flatMap
import moe.boundless.core.model.SavedRepo
import moe.boundless.core.model.backup.BackupCategory
import moe.boundless.core.model.backup.BackupHeader
import moe.boundless.core.model.backup.ImportedNumbers
import moe.boundless.core.model.backup.ReadMarkGroup
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.data.backup.container.ContainerErrors
import moe.boundless.data.backup.json.JsonKind
import moe.boundless.data.backup.json.JsonLimitException
import moe.boundless.data.backup.json.JsonReadException
import moe.boundless.data.backup.json.JsonSyntaxException
import moe.boundless.data.backup.json.JsonTokenizer
import okio.BufferedSource
import okio.IOException
import kotlin.time.Clock

/**
 * Reads a canonical payload (backup 3.2) from a stream that can be opened again for each pass. [inventory] is one skipping
 * pass over the whole file; every section method after it is a fresh pass that seeks its own key and builds one record at
 * a time, so a pass costs the size of one record (backup 11). Keys may come in any order and unknown keys are ignored. A
 * record that cannot be read is skipped and counted in [report]; a file that cannot be read at all is a failure value.
 *
 * The sequences are lazy and single use: consume one fully (or call [close]) before the next pass of the same key. If a
 * stream breaks half way, the sequence ends and [ReadReport.failure] says why, which a caller that must not apply half a
 * section checks after the last element. Not thread safe.
 */
public class BackupReader internal constructor(
    private val openStream: () -> BufferedSource,
    zone: TimeZone = TimeZone.currentSystemDefault(),
    clock: Clock = Clock.System,
    private val gauge: NodeGauge? = null,
    knownInventory: BackupInventory? = null,
) : AutoCloseable {
    /** What the passes skipped or could not finish. */
    public val report: ReadReport = ReadReport()

    private val time = LocalTime(zone, clock)
    private val mapper = RecordMapper(time)
    private var inventoryResult: Outcome<BackupInventory>? = knownInventory?.let { Outcome.Success(it) }
    private val openPasses = ArrayList<Pass>()

    /** The one skipping pass over the file, repeated calls answering from the first. Fails on a file that is not JSON. */
    public fun inventory(): Outcome<BackupInventory> = inventoryResult ?: scanInventory().also { inventoryResult = it }

    /**
     * The envelope. The version must be the int 1, as Flutter checks, else the failure carries the Flutter sentence with
     * the version as Dart prints it (`null` when missing). An `exportedAt` that cannot be read is null, not a failure.
     */
    public fun header(): Outcome<BackupHeader> =
        inventory().flatMap { inventory ->
            if (inventory.version != BackupHeader.FORMAT_VERSION) {
                Outcome.Failure(AppError.InvalidInput(BackupMessages.unsupportedVersion(inventory.versionText)))
            } else {
                Outcome.Success(
                    BackupHeader(
                        version = BackupHeader.FORMAT_VERSION,
                        exportedAtEpochMillis = time.parse(inventory.exportedAtText),
                        importSource = inventory.importSource,
                        kmpFormat = inventory.kmpFormat,
                    ),
                )
            }
        }

    /** The shelves, in file order. Deleted ones are included with their flag; the restore drops them. */
    public fun categories(): Outcome<List<BackupCategory>> =
        drain(PayloadKeys.CATEGORIES, records(PayloadKeys.CATEGORIES) { _, element -> mapper.category(element) })

    /** The titles, one at a time, each with its raw `linkedSources`. */
    public fun library(): Outcome<Sequence<BackupLibraryRecord>> = records(PayloadKeys.LIBRARY) { _, element -> mapper.library(element) }

    /**
     * The history rows, newest as the file lists them. A row without a chapter id is read with
     * [BackupHistory.NO_CHAPTER_ID] so the preview can count it; restore drops it.
     */
    public fun history(): Outcome<Sequence<HistoryRecord>> = records(PayloadKeys.HISTORY) { _, element -> mapper.history(element) }

    /** The read chapters of each title, from `readChapters` (foreign imports only). */
    public fun readMarks(): Outcome<Sequence<ReadMarkGroup>> =
        records(PayloadKeys.READ_CHAPTERS, members = true) { key, element -> readMarkGroup(key, element) }

    /** The chapter numbers read of each title, in thousandths, from `readNumbers` (foreign imports only). */
    public fun importedNumbers(): Outcome<Sequence<ImportedNumbers>> =
        records(PayloadKeys.READ_NUMBERS, members = true) { key, element -> importedNumbersOf(key, element) }

    /** The links from titles to tracker entries. An unknown tracker name is passed through for the port to count. */
    public fun trackingLinks(): Outcome<Sequence<TrackingLink>> =
        records(PayloadKeys.TRACKING_LINKS) { _, element -> mapper.trackingLink(element) }

    /** The saved repositories. */
    public fun repos(): Outcome<List<SavedRepo>> =
        drain(PayloadKeys.REPOS, records(PayloadKeys.REPOS) { _, element -> mapper.repo(element) })

    /** The ids of the installed sources. */
    public fun extensionIds(): Outcome<List<String>> =
        drain(PayloadKeys.EXTENSION_IDS, records(PayloadKeys.EXTENSION_IDS) { _, element -> mapper.extensionId(element) })

    /** The preference blobs by store key, whatever their policy. A store whose value is not an object is skipped. */
    public fun stores(): Outcome<Map<String, JsonObject>> {
        report.begin(PayloadKeys.STORES)
        val pass =
            when (val sought = seek(PayloadKeys.STORES, JsonKind.Object)) {
                is Outcome.Failure -> return sought
                is Outcome.Success -> sought.value ?: return Outcome.Success(emptyMap())
            }
        return guarded(pass) {
            val result = LinkedHashMap<String, JsonObject>()
            val t = pass.tokenizer
            t.beginObject()
            while (t.hasNext()) {
                val key = t.nextName()
                if (t.peekKind() == JsonKind.Object) {
                    result[key] = t.nextElement() as JsonObject
                } else {
                    result.remove(key)
                    t.skipValue()
                    report.skip(PayloadKeys.STORES, "the store $key is not an object")
                }
            }
            t.endObject()
            result
        }
    }

    /** The reading time banked outside the history rows, from `boundlessKmp.historyBankedMs`, 0 for a Flutter file. */
    public fun historyBankedMs(): Outcome<Long> = inventory().flatMap { Outcome.Success(it.historyBankedMs) }

    /** The completed downloads the file lists, metadata only. */
    public fun downloads(): Outcome<Sequence<BackupDownload>> = records(PayloadKeys.DOWNLOADS) { _, element -> mapper.download(element) }

    /** How many download records the file lists. */
    public fun downloadCount(): Outcome<Int> =
        downloads().flatMap { downloads ->
            val count = downloads.count()
            report.failure(PayloadKeys.DOWNLOADS)?.let { Outcome.Failure(it) } ?: Outcome.Success(count)
        }

    /** Closes the streams of passes that were not read to their end. */
    override fun close() {
        for (pass in openPasses.toList()) pass.close()
    }

    private fun scanInventory(): Outcome<BackupInventory> {
        val stream =
            try {
                openStream()
            } catch (e: IOException) {
                return Outcome.Failure(AppError.Storage(ContainerErrors.UNREADABLE))
            }
        return try {
            val inventory = InventoryScanner.scan(JsonTokenizer(stream))
            if (inventory == null) Outcome.Failure(AppError.InvalidInput(BackupMessages.NOT_A_BACKUP)) else Outcome.Success(inventory)
        } catch (e: JsonReadException) {
            Outcome.Failure(errorOf(e))
        } catch (e: IOException) {
            Outcome.Failure(ContainerErrors.of(e))
        } finally {
            closeQuietly(stream)
        }
    }

    // Opens the file and moves to the value of the last member named [key], or answers null when the file has no such member
    // of the [wanted] kind (Dart reads any other value as absent).
    private fun seek(
        key: String,
        wanted: JsonKind,
    ): Outcome<Pass?> {
        val inventory =
            when (val scanned = inventory()) {
                is Outcome.Failure -> return scanned
                is Outcome.Success -> scanned.value
            }
        val target = inventory.lastMemberIndex[key]
        if (target == null || inventory.topLevelKinds[key] != wanted) return Outcome.Success(null)
        val stream =
            try {
                openStream()
            } catch (e: IOException) {
                return Outcome.Failure(AppError.Storage(ContainerErrors.UNREADABLE))
            }
        val tokenizer = JsonTokenizer(stream)
        return try {
            tokenizer.beginObject()
            var index = 0
            while (tokenizer.hasNext()) {
                tokenizer.skipName()
                if (index++ == target) {
                    return Outcome.Success(Pass(tokenizer, stream).also(openPasses::add))
                }
                tokenizer.skipValue()
            }
            closeQuietly(stream)
            Outcome.Failure(AppError.InvalidInput(ContainerErrors.DAMAGED))
        } catch (e: JsonReadException) {
            closeQuietly(stream)
            Outcome.Failure(errorOf(e))
        } catch (e: IOException) {
            closeQuietly(stream)
            Outcome.Failure(ContainerErrors.of(e))
        }
    }

    // Runs [block] over an open pass and closes the pass after it, turning what the stream and the tokenizer throw into values.
    private fun <T> guarded(
        pass: Pass,
        block: () -> T,
    ): Outcome<T> =
        try {
            Outcome.Success(block())
        } catch (e: JsonReadException) {
            Outcome.Failure(errorOf(e))
        } catch (e: IOException) {
            Outcome.Failure(ContainerErrors.of(e))
        } finally {
            pass.close()
        }

    // A lazy pass over the array (or, with [members], the object) at [key], mapping each entry with [map]. Entries [map]
    // refuses with a RecordProblem are skipped and counted.
    private fun <T : Any> records(
        key: String,
        members: Boolean = false,
        map: (name: String?, element: JsonElement) -> T,
    ): Outcome<Sequence<T>> {
        report.begin(key)
        val pass =
            when (val sought = seek(key, if (members) JsonKind.Object else JsonKind.Array)) {
                is Outcome.Failure -> return sought
                is Outcome.Success -> sought.value ?: return Outcome.Success(emptySequence())
            }
        try {
            if (members) pass.tokenizer.beginObject() else pass.tokenizer.beginArray()
        } catch (e: JsonReadException) {
            pass.close()
            return Outcome.Failure(errorOf(e))
        } catch (e: IOException) {
            pass.close()
            return Outcome.Failure(ContainerErrors.of(e))
        }
        return Outcome.Success(RecordIterator(pass, key, members, map).asSequence())
    }

    private fun <T : Any> drain(
        key: String,
        sequence: Outcome<Sequence<T>>,
    ): Outcome<List<T>> =
        sequence.flatMap { items ->
            val list = items.toList()
            report.failure(key)?.let { Outcome.Failure(it) } ?: Outcome.Success(list)
        }

    private fun readMarkGroup(
        key: String?,
        element: JsonElement,
    ): ReadMarkGroup {
        val series = key?.let(ReadMarkGroup::seriesOf) ?: throw RecordProblem("the key $key is not extensionId|mangaId")
        val ids = (element as? JsonArray ?: throw RecordProblem("the chapters of $key are not a list")).mapNotNull(Fields::textOf)
        return ReadMarkGroup(series = series, chapterIds = ids)
    }

    private fun importedNumbersOf(
        key: String?,
        element: JsonElement,
    ): ImportedNumbers {
        val series = key?.let(ReadMarkGroup::seriesOf) ?: throw RecordProblem("the key $key is not extensionId|mangaId")
        val numbers = element as? JsonArray ?: throw RecordProblem("the numbers of $key are not a list")
        // Dart keeps `n.toInt()` of every number and drops the rest.
        val keys =
            numbers.mapNotNull { value ->
                (value as? JsonPrimitive)?.takeIf(Fields::isNumber)?.let { Fields.wholeNumber(it.content) }
            }
        return ImportedNumbers(series = series, numberKeys = keys)
    }

    private fun errorOf(e: JsonReadException): AppError =
        when (e) {
            is JsonSyntaxException -> AppError.InvalidInput(BackupMessages.NOT_VALID_JSON)
            is JsonLimitException -> AppError.InvalidInput(BackupMessages.LIMIT)
        }

    private fun closeQuietly(stream: BufferedSource) {
        try {
            stream.close()
        } catch (ignored: IOException) {
            // Nothing to do for a stream that cannot be closed.
        }
    }

    /** A stream and its tokenizer, closed when the pass ends or the reader does. */
    private inner class Pass(
        val tokenizer: JsonTokenizer,
        private val stream: BufferedSource,
    ) {
        fun close() {
            openPasses.remove(this)
            closeQuietly(stream)
        }
    }

    // Hands out the mapped entries of one pass, reading the next only when asked. Ends, and closes its stream, at the end of
    // the array, at the first failure of the stream, or when the reader is closed.
    private inner class RecordIterator<T : Any>(
        private val pass: Pass,
        private val key: String,
        private val members: Boolean,
        private val map: (name: String?, element: JsonElement) -> T,
    ) : Iterator<T> {
        private var buffered: T? = null
        private var finished = false
        private var position = 0

        override fun hasNext(): Boolean {
            if (buffered != null) return true
            if (finished) return false
            val t = pass.tokenizer
            try {
                while (t.hasNext()) {
                    val name = if (members) t.nextName() else null
                    val before = t.nodesBuilt
                    val element = t.nextElement()
                    val nodes = t.nodesBuilt - before
                    gauge?.created(nodes)
                    position++
                    try {
                        buffered = map(name, element)
                    } catch (problem: RecordProblem) {
                        report.skip(key, "record $position: ${problem.message}")
                    } finally {
                        gauge?.released(nodes)
                    }
                    if (buffered != null) return true
                }
                if (members) t.endObject() else t.endArray()
                finish()
            } catch (e: JsonReadException) {
                stop(errorOf(e))
            } catch (e: IOException) {
                stop(ContainerErrors.of(e))
            }
            return false
        }

        override fun next(): T {
            if (!hasNext()) throw NoSuchElementException()
            val item = buffered ?: throw NoSuchElementException()
            buffered = null
            return item
        }

        private fun stop(error: AppError) {
            report.fail(key, error)
            finish()
        }

        private fun finish() {
            finished = true
            pass.close()
        }
    }
}
