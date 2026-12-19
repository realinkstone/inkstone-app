package moe.boundless.data.backup.importers.mihon

import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SavedRepo
import moe.boundless.core.model.backup.BackupCategory
import moe.boundless.core.model.backup.BackupHeader
import moe.boundless.core.model.backup.ImportedNumbers
import moe.boundless.core.model.backup.ReadMarkGroup
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.data.backup.container.PlainContainer
import moe.boundless.data.backup.container.TempFiles
import moe.boundless.data.backup.format.BackupDownload
import moe.boundless.data.backup.format.BackupLibraryRecord
import moe.boundless.data.backup.format.BackupReader
import moe.boundless.data.backup.format.BackupWriter
import moe.boundless.data.backup.format.NodeGauge
import moe.boundless.data.backup.format.all
import moe.boundless.data.backup.format.clockAt
import moe.boundless.data.backup.format.value
import moe.boundless.data.backup.importers.ImportInput
import moe.boundless.data.backup.importers.ImportReport
import moe.boundless.data.backup.importers.proto.TestProtoWriter
import okio.Buffer
import okio.BufferedSource
import okio.FileSystem

internal const val ASURA: Long = 6247824327199706550L
internal const val MANGADEX: Long = 2499283573021220255L

/** The "now" of a conversion in tests. */
internal const val CONVERTED_AT: Long = 1_800_000_000_000L

internal fun chapterMessage(
    url: String,
    name: String? = null,
    read: Boolean = false,
    number: Float? = null,
    lastPage: Int = 0,
    bookmark: Boolean = false,
): TestProtoWriter {
    val w = TestProtoWriter().string(1, url)
    if (name != null) w.string(2, name)
    if (read) w.boolean(4, true)
    if (bookmark) w.boolean(5, true)
    if (lastPage > 0) w.varint(6, lastPage)
    if (number != null) w.float(9, number)
    return w
}

internal fun historyMessage(
    url: String,
    lastRead: Long,
    duration: Long,
): TestProtoWriter {
    val w = TestProtoWriter().string(1, url)
    if (lastRead > 0) w.varint(2, lastRead)
    if (duration > 0) w.varint(3, duration)
    return w
}

internal fun trackMessage(
    syncId: Int,
    mediaId: Long? = null,
    legacyMediaId: Long? = null,
): TestProtoWriter {
    val w = TestProtoWriter().varint(1, syncId)
    if (legacyMediaId != null) w.varint(3, legacyMediaId)
    if (mediaId != null) w.varint(100, mediaId)
    return w
}

internal fun mangaMessage(
    source: Long,
    url: String,
    title: String? = null,
    favorite: Boolean? = null,
    status: Int = 0,
    cover: String? = null,
    genres: List<String> = emptyList(),
    dateAdded: Long = 0L,
    chapters: List<TestProtoWriter> = emptyList(),
    history: List<TestProtoWriter> = emptyList(),
    tracking: List<TestProtoWriter> = emptyList(),
    categories: List<Long> = emptyList(),
    author: String? = null,
    artist: String? = null,
): TestProtoWriter {
    val w = TestProtoWriter().varint(1, source).string(2, url)
    if (title != null) w.string(3, title)
    if (artist != null) w.string(4, artist)
    if (author != null) w.string(5, author)
    for (genre in genres) w.string(7, genre)
    if (status != 0) w.varint(8, status)
    if (cover != null) w.string(9, cover)
    if (dateAdded > 0) w.varint(13, dateAdded)
    for (chapter in chapters) w.message(16, chapter)
    for (id in categories) w.varint(17, id)
    for (t in tracking) w.message(18, t)
    // Mihon leaves `favorite` out when it is true, its default.
    if (favorite == false) w.boolean(100, false)
    for (row in history) w.message(104, row)
    return w
}

internal fun sourceMessage(
    name: String,
    id: Long,
): TestProtoWriter = TestProtoWriter().string(1, name).varint(2, id)

internal fun categoryMessage(
    name: String,
    order: Int,
): TestProtoWriter = TestProtoWriter().string(1, name).varint(2, order)

internal fun backupBytes(
    manga: List<TestProtoWriter> = emptyList(),
    categories: List<TestProtoWriter> = emptyList(),
    sources: List<TestProtoWriter> = emptyList(),
    repos: Int = 0,
    prefs: Int = 0,
    sourcePrefs: Int = 0,
): ByteArray {
    val w = TestProtoWriter()
    for (m in manga) w.message(1, m)
    for (c in categories) w.message(2, c)
    for (s in sources) w.message(101, s)
    for (i in 0 until prefs) w.message(104, TestProtoWriter().string(1, "pref_$i"))
    for (i in 0 until sourcePrefs) w.message(105, TestProtoWriter().string(1, "source_$i"))
    for (i in 0 until repos) w.message(106, TestProtoWriter().string(1, "https://repo$i.example"))
    return w.build()
}

/** A conversion and the file it wrote, read back through the canonical reader the restore uses. */
internal class Converted(
    val outcome: Outcome<Unit>,
    val report: ImportReport,
    private val reader: BackupReader?,
    /** The files left in the output directory. A failed conversion leaves none, not even a temp file. */
    val leftOver: List<String> = emptyList(),
) {
    val header: BackupHeader get() = requireReader().header().value()
    val library: List<LibraryEntry> get() = requireReader().library().all().map { it.entry }
    val libraryRecords: List<BackupLibraryRecord> get() = requireReader().library().all()
    val stores: Map<String, JsonObject> get() = requireReader().stores().value()
    val downloads: List<BackupDownload> get() = requireReader().downloads().all()
    val repos: List<SavedRepo> get() = requireReader().repos().value()
    val extensionIds: List<String> get() = requireReader().extensionIds().value()
    val categories: List<BackupCategory> get() = requireReader().categories().value()
    val history: List<HistoryRecord> get() = requireReader().history().all()
    val readMarks: List<ReadMarkGroup> get() = requireReader().readMarks().all()
    val readNumbers: List<ImportedNumbers> get() = requireReader().importedNumbers().all()
    val links: List<TrackingLink> get() = requireReader().trackingLinks().all()

    /** The notes as the file carries them, which the result sheet shows. */
    val fileNotes: List<String> get() = requireReader().inventory().value().notes

    /** What the reader could not read across every section, which must stay zero for a file this importer wrote. */
    fun skippedWhileReading(): Int {
        library
        categories
        history
        readMarks
        readNumbers
        links
        return requireReader().report.totalSkipped
    }

    private fun requireReader(): BackupReader = reader ?: error("the conversion failed: $outcome")
}

/** Converts [bytes] with the Mihon importer into a temp file, finishes or aborts the writer, and hands over what came out. */
internal fun converting(
    bytes: ByteArray,
    now: Long = CONVERTED_AT,
    gauge: NodeGauge? = null,
    maxMessageBytes: Long = MihonSchema.MAX_MESSAGE_BYTES,
    block: (Converted) -> Unit,
) = convertingFrom({ Buffer().write(bytes) }, now, gauge, maxMessageBytes = maxMessageBytes, block = block)

/** [converting] over a source that is opened afresh for each pass. */
internal fun convertingFrom(
    open: () -> BufferedSource,
    now: Long = CONVERTED_AT,
    gauge: NodeGauge? = null,
    active: () -> Boolean = { true },
    maxMessageBytes: Long = MihonSchema.MAX_MESSAGE_BYTES,
    block: (Converted) -> Unit,
) {
    TempFiles.use { files ->
        val target = files.file("converted.boundlessbk")
        val writer = BackupWriter.create(target, null, null).value()
        val report = ImportReport()
        val input = ImportInput(files.file("original.tachibk"), { Outcome.Success(open()) }, active)
        val outcome = MihonImporter(clockAt(now), gauge, maxMessageBytes).convert(input, writer, report)
        val reader =
            if (outcome is Outcome.Success) {
                writer.finish().value()
                BackupReader({ PlainContainer().open(target).value() })
            } else {
                writer.abort()
                null
            }
        val left = FileSystem.SYSTEM.list(files.dir).filter { it != target && it.name != "original.tachibk" }
        block(Converted(outcome, report, reader, left.map { it.name }))
        reader?.close()
    }
}
