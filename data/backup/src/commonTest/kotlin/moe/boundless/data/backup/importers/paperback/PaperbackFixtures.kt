package moe.boundless.data.backup.importers.paperback

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import moe.boundless.core.common.Outcome
import moe.boundless.data.backup.container.PlainContainer
import moe.boundless.data.backup.container.TempFiles
import moe.boundless.data.backup.format.BackupReader
import moe.boundless.data.backup.format.BackupWriter
import moe.boundless.data.backup.format.clockAt
import moe.boundless.data.backup.format.value
import moe.boundless.data.backup.importers.ImportInput
import moe.boundless.data.backup.importers.ImportReport
import moe.boundless.data.backup.importers.mihon.Converted
import okio.Buffer
import okio.FileSystem
import okio.buffer

/** 2025-01-01T00:00:00Z in seconds since Apple's 2001-01-01 reference date. */
internal const val JAN_2025: Double = 757_382_400.0

/** The "now" of a conversion in tests. */
internal const val NOW: Long = 1_800_000_000_000L

internal fun ref(
    type: String,
    id: String,
): JsonObject =
    buildJsonObject {
        put("type", type)
        put("id", id)
    }

internal fun sourceManga(
    id: String,
    sourceId: String,
    mangaId: String,
    infoId: String,
): JsonObject =
    buildJsonObject {
        put("id", id)
        put("sourceId", sourceId)
        put("mangaId", mangaId)
        put("mangaInfo", ref("__MANGA_INFO_V4", infoId))
    }

internal fun tagGroup(
    label: String,
    vararg tags: String,
): JsonObject =
    buildJsonObject {
        put("label", label)
        put("id", label)
        putJsonArray("tags") {
            for (tag in tags) {
                add(
                    buildJsonObject {
                        put("label", tag)
                        put("id", tag.lowercase())
                    },
                )
            }
        }
    }

internal fun info(
    id: String,
    titles: List<String> = listOf("Untitled"),
    image: String? = null,
    status: String = "Ongoing",
    hentai: Boolean = false,
    tags: List<JsonObject> = emptyList(),
): JsonObject =
    buildJsonObject {
        put("id", id)
        put("titles", JsonArray(titles.map { JsonPrimitive(it) }))
        put("image", image ?: "")
        put("status", status)
        put("hentai", hentai)
        put("tags", JsonArray(tags))
        put("author", "Unknown")
    }

internal fun chapter(
    key: String,
    sourceMangaId: String,
    chapterId: String,
    number: Double? = 1.0,
    name: String? = null,
): JsonObject =
    buildJsonObject {
        put("id", key)
        put("chapterId", chapterId)
        if (number != null) put("chapNum", number)
        if (name != null) put("name", name)
        put("sourceManga", ref("__SOURCE_MANGA_V4", sourceMangaId))
    }

internal fun marker(
    chapterKey: String,
    completed: Boolean = true,
    hidden: Boolean = false,
    time: Double = JAN_2025,
    lastPage: Int = 9,
    totalPages: Int = 10,
): JsonObject =
    buildJsonObject {
        put("chapter", ref("__CHAPTER_V4", chapterKey))
        put("completed", completed)
        put("hidden", hidden)
        put("time", time)
        put("lastPage", lastPage)
        put("totalPages", totalPages)
    }

internal fun tab(
    id: String,
    name: String,
    order: Int,
): JsonObject =
    buildJsonObject {
        put("id", id)
        put("name", name)
        put("sortOrder", order)
    }

internal fun libraryRow(
    id: String,
    primaryId: String,
    secondary: List<String> = emptyList(),
    tabs: List<JsonObject> = emptyList(),
    tracked: Boolean = false,
    bookmarked: Double = JAN_2025,
): JsonObject =
    buildJsonObject {
        put("id", id)
        put("primarySource", ref("__SOURCE_MANGA_V4", primaryId))
        put("secondarySources", JsonArray(secondary.map { ref("__SOURCE_MANGA_V4", it) }))
        put("libraryTabs", JsonArray(tabs))
        put("trackedSources", if (tracked) buildJsonArray { add(JsonPrimitive("anilist")) } else JsonArray(emptyList()))
        put("dateBookmarked", bookmarked)
    }

internal fun dictionary(vararg members: Pair<String, JsonElement>): JsonObject = JsonObject(members.toMap())

/** The archive of the Dart tests: the five entries, the markers split into shards. */
internal fun archive(
    library: JsonObject = JsonObject(emptyMap()),
    sources: JsonObject = JsonObject(emptyMap()),
    infos: JsonObject = JsonObject(emptyMap()),
    chapters: JsonObject = JsonObject(emptyMap()),
    markerShards: List<JsonObject> = emptyList(),
    folder: String = "",
): ByteArray {
    val entries = LinkedHashMap<String, ByteArray>()
    entries["$folder${PaperbackSchema.ENTRY_LIBRARY}"] = library.toString().encodeToByteArray()
    entries["$folder${PaperbackSchema.ENTRY_SOURCE_MANGA}"] = sources.toString().encodeToByteArray()
    entries["$folder${PaperbackSchema.ENTRY_MANGA_INFO}"] = infos.toString().encodeToByteArray()
    entries["$folder${PaperbackSchema.ENTRY_CHAPTER}"] = chapters.toString().encodeToByteArray()
    markerShards.forEachIndexed { index, shard ->
        entries["$folder${PaperbackSchema.ENTRY_PROGRESS_PREFIX}-${index + 1}"] = shard.toString().encodeToByteArray()
    }
    return zipOf(entries)
}

/** Converts the archive [bytes] with the Paperback importer into a temp file and hands over what came out. */
internal fun convertingArchive(
    bytes: ByteArray,
    now: Long = NOW,
    maxEntryBytes: Long = PaperbackSchema.MAX_ENTRY_BYTES,
    active: () -> Boolean = { true },
    block: (Converted) -> Unit,
) {
    TempFiles.use { files ->
        val original = files.write("original.pas4", bytes)
        val target = files.file("converted.boundlessbk")
        val writer = BackupWriter.create(target, null, null).value()
        val report = ImportReport()
        val input = ImportInput(original, { Outcome.Success(FileSystem.SYSTEM.source(original).buffer()) }, active)
        val outcome = PaperbackImporter(FileSystem.SYSTEM, clockAt(now), maxEntryBytes).convert(input, writer, report)
        val reader =
            if (outcome is Outcome.Success) {
                writer.finish().value()
                BackupReader({ PlainContainer().open(target).value() })
            } else {
                writer.abort()
                null
            }
        val left = FileSystem.SYSTEM.list(files.dir).filter { it != target && it.name != "original.pas4" }
        block(Converted(outcome, report, reader, left.map { it.name }))
        reader?.close()
    }
}

/** A zip of stored entries, which is all okio's zip file system needs to read. */
internal fun zipOf(entries: Map<String, ByteArray>): ByteArray {
    val out = Buffer()
    val central = Buffer()
    var count = 0
    for ((name, data) in entries) {
        val offset = out.size
        val nameBytes = name.encodeToByteArray()
        val crc = crc32(data)
        out.writeIntLe(LOCAL_SIGNATURE)
        out.writeShortLe(VERSION)
        out.writeShortLe(0)
        out.writeShortLe(0)
        out.writeShortLe(0)
        out.writeShortLe(DOS_DATE)
        out.writeIntLe(crc.toInt())
        out.writeIntLe(data.size)
        out.writeIntLe(data.size)
        out.writeShortLe(nameBytes.size)
        out.writeShortLe(0)
        out.write(nameBytes)
        out.write(data)

        central.writeIntLe(CENTRAL_SIGNATURE)
        central.writeShortLe(VERSION)
        central.writeShortLe(VERSION)
        central.writeShortLe(0)
        central.writeShortLe(0)
        central.writeShortLe(0)
        central.writeShortLe(DOS_DATE)
        central.writeIntLe(crc.toInt())
        central.writeIntLe(data.size)
        central.writeIntLe(data.size)
        central.writeShortLe(nameBytes.size)
        central.writeShortLe(0)
        central.writeShortLe(0)
        central.writeShortLe(0)
        central.writeShortLe(0)
        central.writeIntLe(0)
        central.writeIntLe(offset.toInt())
        central.write(nameBytes)
        count++
    }
    val centralOffset = out.size
    val centralSize = central.size
    out.writeAll(central)
    out.writeIntLe(END_SIGNATURE)
    out.writeShortLe(0)
    out.writeShortLe(0)
    out.writeShortLe(count)
    out.writeShortLe(count)
    out.writeIntLe(centralSize.toInt())
    out.writeIntLe(centralOffset.toInt())
    out.writeShortLe(0)
    return out.readByteArray()
}

private const val LOCAL_SIGNATURE = 0x04034b50
private const val CENTRAL_SIGNATURE = 0x02014b50
private const val END_SIGNATURE = 0x06054b50
private const val VERSION = 20
private const val DOS_DATE = 0x21

private val crcTable: IntArray =
    IntArray(256) { n ->
        var c = n
        repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor -0x12477ce0 else c ushr 1 }
        c
    }

private fun crc32(data: ByteArray): Long {
    var c = -1
    for (b in data) c = crcTable[(c xor b.toInt()) and 0xff] xor (c ushr 8)
    return (c.inv()).toLong() and 0xffffffffL
}
