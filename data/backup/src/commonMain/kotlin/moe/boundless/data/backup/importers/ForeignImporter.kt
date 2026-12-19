package moe.boundless.data.backup.importers

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.backup.BackupOrigin
import moe.boundless.data.backup.format.BackupWriter
import moe.boundless.data.backup.json.JsonKind
import okio.BufferedSource
import okio.Path
import kotlin.coroutines.cancellation.CancellationException

/**
 * Turns another app's backup into the canonical payload (backup 8.1). The opener asks each registered importer whether it
 * [claims] a file, runs the one that does, and reads what it wrote like any other backup, so the sections dialog, the
 * preview and the restore rules are the same for every origin. A converter never touches the database.
 */
public interface ForeignImporter {
    /** The app this importer reads. */
    public val origin: BackupOrigin

    /** Whether [probe] looks like a file of [origin]. Cheap: the probe is all that is known about the file. */
    public fun claims(probe: ImportProbe): Boolean

    /**
     * Reads [input] and writes the canonical payload to [out]; the opener finishes [out] after a success. A file that is
     * not of [origin], or that cannot be read, is a failure, never a throw. Blocking: the caller runs it on its IO
     * dispatcher and cancels through [ImportInput.isActive].
     */
    public fun convert(
        input: ImportInput,
        out: BackupWriter,
        report: ImportReport,
    ): Outcome<Unit>
}

/** The kinds of file container a foreign importer is offered. Gzip and encryption are already off by then. */
public enum class ImportContainerKind {
    /** JSON text: this app's payload, a legacy file or a Boundless 2 backup. */
    Json,

    /** Protobuf bytes: a Mihon backup with its gzip layer off. */
    Protobuf,

    /** A zip archive: a Paperback backup. */
    Zip,
}

/**
 * All that is known about a file before an importer is chosen. For a JSON file the inventory pass records each top level
 * key's kind and, since `isRnBackup` needs exactly these, the keys of the first history and library elements.
 */
public class ImportProbe(
    /** The container the opener found. */
    public val container: ImportContainerKind,
    /** The kind of each top level key of a JSON object, last occurrence winning. Empty for other containers. */
    public val topLevelKinds: Map<String, JsonKind> = emptyMap(),
    /** The `version` when it is an integer literal that fits an Int, else null. */
    public val version: Int? = null,
    /** The kind of each key of the first element of `history`, empty when there is none or it is not an object. */
    public val firstHistoryKinds: Map<String, JsonKind> = emptyMap(),
    /** The kind of each key of the first element of `library`, empty when there is none or it is not an object. */
    public val firstLibraryKinds: Map<String, JsonKind> = emptyMap(),
    /** For a zip, the names of the files inside it, so importers of two zip based apps can tell their files apart. */
    public val zipEntries: List<String> = emptyList(),
) {
    /** The kind of top level [key], or null when the file has no such key. */
    public fun kindOf(key: String): JsonKind? = topLevelKinds[key]
}

/** The file an importer converts: where it is and how to read its inflated bytes again. */
public class ImportInput(
    /** The file as the reader picked it (a zip is read from here). */
    public val path: Path,
    private val opener: () -> Outcome<BufferedSource>,
    private val active: () -> Boolean = { true },
) {
    /** Opens the inflated bytes from the start. Call again for another pass. The caller closes the source. */
    public fun open(): Outcome<BufferedSource> = opener()

    /** Whether the import is still wanted. A converter checks this between records. */
    public fun isActive(): Boolean = active()

    /** Throws [CancellationException] when the import is no longer wanted, so a long conversion stops. */
    public fun ensureActive() {
        if (!active()) throw CancellationException("The import was cancelled.")
    }
}

/** What a conversion reports besides the file: the [notes] a reader is shown and named [counters]. */
public class ImportReport {
    private val noteList = ArrayList<String>()
    private val counterMap = LinkedHashMap<String, Int>()

    /** What the file held that has no home here, one sentence each ("12 bookmarked chapters"). */
    public val notes: List<String> get() = noteList

    /** Named counts, such as titles converted or skipped. */
    public val counters: Map<String, Int> get() = counterMap

    /** Adds a note. A blank one is ignored. */
    public fun note(text: String) {
        if (text.isNotBlank()) noteList.add(text)
    }

    /** Adds [by] to the counter [name]. */
    public fun count(
        name: String,
        by: Int = 1,
    ) {
        counterMap[name] = (counterMap[name] ?: 0) + by
    }
}
