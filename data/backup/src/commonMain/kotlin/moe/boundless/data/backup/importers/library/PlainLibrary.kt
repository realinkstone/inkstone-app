package moe.boundless.data.backup.importers.library

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.flatMap
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.backup.BackupCategory
import moe.boundless.core.model.backup.ImportedNumbers
import moe.boundless.core.model.backup.ReadMarkGroup
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.data.backup.format.BackupLibraryRecord
import moe.boundless.data.backup.format.BackupWriter
import moe.boundless.data.backup.importers.ImportReport
import moe.boundless.data.backup.importers.mihon.ForeignText

/** One chapter of another app's backup that carries something of the reader's: read, or read at a time. */
internal class PlainChapter(
    val id: String,
    val number: Double?,
    val name: String?,
    val read: Boolean,
    val readAt: Long?,
)

/** One title of another app's library, in the few words every app shares. */
internal class PlainTitle(
    val series: SeriesRef,
    val sourceLabel: String,
    val title: String,
    val cover: String?,
    val genres: List<String>,
    val status: String?,
    val medium: SourceMedium?,
    val addedAt: Long?,
    val shelves: List<String>,
    val chapters: List<PlainChapter>,
)

/**
 * Writes a library read from another app (Sumizuri, Mangayomi) as this app's backup: titles, shelves by name, read chapters
 * by id and by number (for migration to another source) and one history row per chapter read at a known time.
 */
internal object PlainLibrary {
    fun write(
        appName: String,
        titles: List<PlainTitle>,
        out: BackupWriter,
        report: ImportReport,
        now: Long,
    ): Outcome<Unit> {
        val shelfIds = LinkedHashMap<String, String>()
        for (t in titles) {
            for (s in t.shelves) {
                val name = s.trim()
                if (name.isNotEmpty() && name !in shelfIds) shelfIds[name] = "import-shelf-${shelfIds.size}"
            }
        }
        val categories =
            shelfIds.entries.mapIndexed {
                i,
                (name, id),
                ->
                BackupCategory(Category(id = id, name = name, sortOrder = i, updatedAtEpochMillis = 0L))
            }
        val seen = HashSet<SeriesRef>()
        val library = ArrayList<BackupLibraryRecord>()
        val history = ArrayList<HistoryRecord>()
        val readIds = ArrayList<ReadMarkGroup>()
        val readNumbers = ArrayList<ImportedNumbers>()
        for (t in titles) {
            if (!seen.add(t.series)) continue
            val added = t.addedAt?.takeIf { it > 0 } ?: now
            library +=
                BackupLibraryRecord(
                    LibraryEntry(
                        series = t.series,
                        sourceLabel = t.sourceLabel,
                        title = t.title,
                        subtitle = null,
                        coverUrl = t.cover,
                        imageHeaders = null,
                        genres = t.genres,
                        contentRating = null,
                        status = t.status,
                        medium = t.medium,
                        knownChapterCount = t.chapters.size.takeIf { it > 0 },
                        newChapterCount = 0,
                        pinned = false,
                        trackerScore = null,
                        latestChapterAtEpochMillis = null,
                        addedAtEpochMillis = added,
                        updatedAtEpochMillis = added,
                        categoryIds = t.shelves.mapNotNull { shelfIds[it.trim()] }.toSet(),
                        lastCheckedAtEpochMillis = null,
                    ),
                )
            val read = t.chapters.filter { it.read }
            if (read.isNotEmpty()) {
                readIds += ReadMarkGroup(t.series, read.map { ForeignText.keyPart(it.id) }.distinct())
                val keys = read.mapNotNull { c -> c.number?.let { ImportedNumbers.keyOf(it) } }.distinct()
                if (keys.isNotEmpty()) readNumbers += ImportedNumbers(t.series, keys)
            }
            for (c in t.chapters) {
                val at = c.readAt?.takeIf { it in 1..MAX_TIME } ?: continue
                history +=
                    HistoryRecord(
                        series = t.series,
                        chapterId = ForeignText.keyPart(c.id),
                        sourceLabel = t.sourceLabel,
                        title = t.title,
                        chapterLabel = c.name ?: c.number?.let { "Chapter ${numberText(it)}" } ?: "Chapter",
                        chapterIndex = 0,
                        chapterNumber = c.number,
                        progressFraction = if (c.read) 1.0 else 0.0,
                        timeReadMs = 0L,
                        isNovel = t.medium == SourceMedium.Novel,
                        timestampEpochMillis = at,
                        updatedAtEpochMillis = at,
                        coverUrl = t.cover,
                    )
            }
        }
        report.count("titles", library.size)
        report.count("shelves", categories.size)
        report.count("read chapters", readIds.sumOf { it.chapterIds.size })
        return out
            .header(now, importSource = appName, importNotes = report.notes)
            .flatMap { out.library(library.asSequence()) }
            .flatMap { out.categories(categories.asSequence()) }
            .flatMap { out.history(history.asSequence()) }
            .flatMap { out.readChapters(readIds.asSequence()) }
            .flatMap { out.readNumbers(readNumbers.asSequence()) }
    }

    private fun numberText(n: Double): String = if (n == kotlin.math.floor(n)) n.toLong().toString() else n.toString()

    // Dart's largest date, as the Flutter format holds it.
    private const val MAX_TIME: Long = 8_640_000_000_000_000L
}

// Small readers over a parsed JSON tree that never throw: a missing or odd value is null.
internal fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString || it.content != "null" }?.content?.takeIf { it.isNotBlank() }

internal fun JsonObject.flag(key: String): Boolean =
    (this[key] as? JsonPrimitive)?.let { it.booleanOrNull ?: (it.longOrNull == 1L) } ?: false

internal fun JsonObject.number(key: String): Double? = (this[key] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.content.toDoubleOrNull() }

/** A time in milliseconds, written as a number or as text; a value that looks like seconds is scaled up. */
internal fun JsonObject.time(key: String): Long? {
    val p = this[key] as? JsonPrimitive ?: return null
    val v = p.longOrNull ?: p.content.toLongOrNull() ?: p.doubleOrNull?.toLong() ?: return null
    return when {
        v <= 0 -> null
        v < 100_000_000_000L -> v * 1000
        else -> v
    }
}

internal fun JsonObject.list(key: String): List<JsonObject> = (this[key] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()

internal fun JsonObject.strings(key: String): List<String> =
    when (val v: JsonElement? = this[key]) {
        is JsonArray -> {
            v.mapNotNull { (it as? JsonPrimitive)?.content?.trim()?.takeIf { s -> s.isNotEmpty() } }
        }

        is JsonPrimitive -> {
            v.content
                .split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() && it != "null" }
        }

        else -> {
            emptyList()
        }
    }
