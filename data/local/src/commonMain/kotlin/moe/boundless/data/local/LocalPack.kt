package moe.boundless.data.local

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.downloads.export.StoredZip
import okio.FileSystem
import okio.IOException
import okio.Path
import kotlin.time.Clock

/** One title of Local Files as the Google Drive copy sees it. */
public data class LocalPackEntry(
    val id: String,
    val title: String,
    /** About what its zip takes: the bytes of its chapters. */
    val bytes: Long,
    /** Changes whenever the title, its chapters or its cover change; equal signatures mean the copy in Drive is current. */
    val signature: String,
)

/** What restoring one title did. */
public enum class LocalPackRestore { Added, AlreadyHere }

/**
 * A title of Local Files packed into one zip, and back: the files it keeps on disk and a description of the title and its chapters.
 * A PDF's drawn pages are left out (they are drawn again on first open); the PDF itself goes in.
 */
public interface LocalPack {
    /** Every imported title. */
    public suspend fun entries(): List<LocalPackEntry>

    /** Whether the title is already on this device. */
    public suspend fun has(seriesId: String): Boolean

    /** Writes the zip of a title to [target]. */
    public suspend fun pack(
        seriesId: String,
        target: Path,
    ): Outcome<Unit>

    /** Puts the title in [source] back: its files and its rows. A title already here is left alone. */
    public suspend fun restore(source: Path): Outcome<LocalPackRestore>
}

internal class DefaultLocalPack(
    private val library: LocalLibrary,
    private val files: LocalFiles,
    private val fileSystem: FileSystem,
    private val clock: Clock = Clock.System,
) : LocalPack {
    override suspend fun entries(): List<LocalPackEntry> =
        library.allSeries().map { series ->
            val chapters = library.chapters(series.id)
            LocalPackEntry(series.id, series.title, chapters.sumOf { it.byteSize }, signatureOf(series, chapters))
        }

    override suspend fun has(seriesId: String): Boolean = library.series(seriesId) != null

    override suspend fun pack(
        seriesId: String,
        target: Path,
    ): Outcome<Unit> {
        val series = library.series(seriesId) ?: return Outcome.Failure(AppError.NotFound("This title no longer exists."))
        val chapters = library.chapters(seriesId)
        return try {
            StoredZip.write(
                fileSystem,
                target,
                clock.now().toEpochMilliseconds(),
                texts = listOf(META_NAME to describe(series, chapters)),
                files = packedFiles(files.seriesDir(seriesId)),
            )
            Outcome.Success(Unit)
        } catch (e: IOException) {
            Outcome.Failure(AppError.Storage("${series.title} could not be packed: ${e.message ?: e}"))
        } catch (e: moe.boundless.core.model.export.ExportException) {
            Outcome.Failure(AppError.Storage("${series.title} could not be packed: ${e.message}"))
        }
    }

    override suspend fun restore(source: Path): Outcome<LocalPackRestore> {
        val archive =
            try {
                ZipArchive(fileSystem, source)
            } catch (e: IOException) {
                return Outcome.Failure(AppError.InvalidInput("That is not a Local Files copy."))
            }
        val meta =
            archive.read(META_NAME)?.decodeToString()?.let { text ->
                try {
                    Json.parseToJsonElement(text).jsonObject
                } catch (_: Exception) {
                    null
                }
            } ?: return Outcome.Failure(AppError.InvalidInput("That is not a Local Files copy."))
        val (series, chapters) =
            parse(meta)
                ?: return Outcome.Failure(AppError.InvalidInput("That Local Files copy is from a newer version of the app."))
        if (library.series(series.id) != null) return Outcome.Success(LocalPackRestore.AlreadyHere)
        val dir = files.seriesDir(series.id)
        return try {
            archive.extractTo(dir)
            fileSystem.delete(dir / META_NAME, mustExist = false)
            library.addSeries(series)
            for (chapter in chapters) library.addChapter(chapter)
            Outcome.Success(LocalPackRestore.Added)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) {
                files.deleteSeries(series.id)
                throw e
            }
            runCatching { library.removeSeries(series.id) }
            files.deleteSeries(series.id)
            Outcome.Failure(AppError.Storage("${series.title} could not be restored: ${e.message ?: e}"))
        }
    }

    /** Every file of the title except what the reader draws again: a PDF's page pictures and half written files. */
    private fun packedFiles(dir: Path): List<Pair<String, Path>> {
        val all = files.filesIn(dir)
        val drawn =
            all
                .filter { (name, _) ->
                    name.endsWith("/${DefaultLocalImporter.PDF_SOURCE}")
                }.map { it.first.substringBeforeLast('/') }
                .toSet()
        return all.filter { (name, _) ->
            val folder = name.substringBeforeLast('/', "")
            val leaf = name.substringAfterLast('/')
            !name.endsWith(".part") && !(folder in drawn && PAGE_PICTURE.matches(leaf)) && leaf != META_NAME
        }
    }

    private fun signatureOf(
        series: ImportedSeries,
        chapters: List<ImportedChapter>,
    ): String {
        val cover = series.coverFile?.let { fileSystem.metadataOrNull(files.coverFile(series.id, it))?.size } ?: 0L
        val text =
            buildString {
                append(
                    series.title,
                ).append('|').append(series.author).append('|').append(series.summary).append('|').append(series.coverFile)
                append('|').append(series.coverCheckVersion).append('|').append(cover)
                for (c in chapters) {
                    append(
                        '|',
                    ).append(
                        c.id,
                    ).append(
                        ':',
                    ).append(c.title)
                        .append(':')
                        .append(c.number)
                        .append(':')
                        .append(c.byteSize)
                        .append(':')
                        .append(c.pageCount)
                }
            }
        return fnv(text)
    }

    private fun describe(
        series: ImportedSeries,
        chapters: List<ImportedChapter>,
    ): String =
        buildJsonObject {
            put("version", VERSION)
            put(
                "series",
                buildJsonObject {
                    put("id", series.id)
                    put("title", series.title)
                    put("author", series.author)
                    put("summary", series.summary)
                    put("coverFile", series.coverFile)
                    put("medium", series.medium.stored)
                    put("coverCheckVersion", series.coverCheckVersion)
                    put("createdAt", series.createdAtEpochMillis)
                },
            )
            put(
                "chapters",
                buildJsonArray {
                    for (c in chapters) {
                        add(
                            buildJsonObject {
                                put("id", c.id)
                                put("title", c.title)
                                put("number", c.number)
                                put("format", c.format.stored)
                                put("pageCount", c.pageCount)
                                put("isProse", c.isProse)
                                put("byteSize", c.byteSize)
                                put("sourceFileName", c.sourceFileName)
                                put("createdAt", c.createdAtEpochMillis)
                            },
                        )
                    }
                },
            )
        }.toString()

    private fun parse(meta: JsonObject): Pair<ImportedSeries, List<ImportedChapter>>? {
        if ((meta["version"]?.jsonPrimitive?.intOrNull ?: return null) > VERSION) return null
        val s = meta["series"]?.jsonObject ?: return null
        val id = s.text("id") ?: return null
        val series =
            ImportedSeries(
                id = id,
                title = s.text("title") ?: return null,
                author = s.text("author"),
                summary = s.text("summary"),
                coverFile = s.text("coverFile"),
                medium = LocalMedium.ofStored(s.text("medium")),
                coverCheckVersion = s["coverCheckVersion"]?.jsonPrimitive?.intOrNull,
                createdAtEpochMillis = s["createdAt"]?.jsonPrimitive?.longOrNull ?: clock.now().toEpochMilliseconds(),
            )
        val list = (meta["chapters"] as? JsonArray ?: return null).map { it.jsonObject }
        val chapters =
            list.map { c ->
                ImportedChapter(
                    id = c.text("id") ?: return null,
                    seriesId = id,
                    title = c.text("title") ?: return null,
                    number = c["number"]?.jsonPrimitive?.doubleOrNull ?: return null,
                    format = ImportedFormat.ofStored(c.text("format")),
                    pageCount = c["pageCount"]?.jsonPrimitive?.intOrNull,
                    isProse = c["isProse"]?.jsonPrimitive?.booleanOrNull ?: false,
                    byteSize = c["byteSize"]?.jsonPrimitive?.longOrNull ?: 0L,
                    sourceFileName = c.text("sourceFileName"),
                    createdAtEpochMillis = c["createdAt"]?.jsonPrimitive?.longOrNull ?: clock.now().toEpochMilliseconds(),
                )
            }
        return series to chapters
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

    private fun fnv(text: String): String {
        var hash = FNV_OFFSET
        for (byte in text.encodeToByteArray()) hash = (hash xor byte.toUByte().toULong()) * FNV_PRIME
        return hash.toString(HEX)
    }

    private companion object {
        const val META_NAME = "boundless-series.json"
        const val VERSION = 1
        const val HEX = 16
        const val FNV_OFFSET = 0xcbf29ce484222325uL
        const val FNV_PRIME = 0x100000001b3uL
        val PAGE_PICTURE = Regex("""page-\d{4,}\.jpg""")
    }
}
