package moe.boundless.data.backup.importers.paperback

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.BackupCategory
import moe.boundless.core.model.backup.ImportedNumbers
import moe.boundless.core.model.backup.ReadMarkGroup
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.data.backup.format.BackupLibraryRecord
import moe.boundless.data.backup.importers.ImportInput
import moe.boundless.data.backup.importers.ImportReport
import moe.boundless.data.backup.importers.mihon.ForeignText
import moe.boundless.data.backup.json.JsonKind
import moe.boundless.data.backup.json.JsonLimitException
import moe.boundless.data.backup.json.JsonReadException
import moe.boundless.data.backup.json.JsonTokenizer
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.use
import kotlin.math.roundToInt

/** What a Paperback archive holds, in the canonical records, ready for the writer. */
internal class PaperbackConversion(
    val library: List<BackupLibraryRecord>,
    val categories: List<BackupCategory>,
    val history: List<HistoryRecord>,
    val readChapters: List<ReadMarkGroup>,
    val readNumbers: List<ImportedNumbers>,
)

/**
 * Converts the entries of a Paperback archive into canonical records (backup 8.3). Each entry is a JSON dictionary keyed by
 * Paperback's own record ids and is streamed one record at a time into the few fields a record is used for, so the biggest
 * entry (every chapter Paperback ever listed) costs a compact table and not a tree. The progress markers are read last,
 * against that table, and are never held at all.
 *
 * Every title is filed under a `paperback-<source id>` source no installed source has, because the ids a source hands out
 * differ between apps and between versions of the same source: Library Migration moves a title to the source the reader
 * picks and carries the read chapters over by chapter number. One history row is kept per title, the chapter read last.
 * Hidden markers stay read and leave history. Every dropped thing becomes a note on [report]. Not thread safe, one use.
 */
internal class PaperbackConverter(
    private val input: ImportInput,
    private val zip: FileSystem,
    private val report: ImportReport,
    private val now: Long,
    private val maxEntryBytes: Long = PaperbackSchema.MAX_ENTRY_BYTES,
) {
    // One title on one source, as the archive's SOURCE_MANGA record and its MANGA_INFO record describe it.
    private class SourceManga(
        val sourceId: String,
        val mangaId: String,
        val infoId: String?,
    )

    private class Info(
        val titles: List<String>,
        val cover: String?,
        val status: String?,
        val restricted: Boolean,
        val genres: List<String>,
    )

    private class TitleRef(
        val id: String,
        val series: SeriesRef,
        val sourceLabel: String,
        val title: String,
        val cover: String?,
        val info: Info?,
    )

    private class ChapterRow(
        val chapterId: String,
        val number: Double?,
        val name: String?,
        val ownerId: String?,
    )

    private class LibraryRow(
        val primaryId: String?,
        val tabs: List<Tab>,
        val secondaryIds: List<String>,
        val tracked: Boolean,
        val dateBookmarked: Double?,
    )

    private class Tab(
        val id: String,
        val name: String,
        val order: Int,
    )

    // The marker kept for each title: the one read last, whether or not it is finished.
    private class Latest(
        val chapter: ChapterRow,
        val completed: Boolean,
        val lastPage: Double,
        val totalPages: Double,
        val time: Double,
    )

    private val sourceManga = HashMap<String, SourceManga>()
    private val infos = HashMap<String, Info>()
    private val chapters = HashMap<String, ChapterRow>()
    private val chapterCounts = HashMap<String, Int>()
    private val titles = HashMap<String, TitleRef?>()
    private val readChapters = LinkedHashMap<SeriesRef, LinkedHashSet<String>>()
    private val readNumbers = LinkedHashMap<SeriesRef, LinkedHashSet<Long>>()
    private val latest = LinkedHashMap<String, Latest>()
    private val tally = Tally()

    private class Tally {
        var unreadable = 0
        var positions = 0
        var unnumberedRead = 0
        var visibleMarkers = 0
        var trackedTitles = 0
    }

    /** Runs every entry. A failure is a value; a cancelled import throws what [ImportInput.ensureActive] throws. */
    fun convert(): Outcome<PaperbackConversion> {
        val entries = entryPaths()
        val library = entries.named[PaperbackSchema.ENTRY_LIBRARY]
        val sources = entries.named[PaperbackSchema.ENTRY_SOURCE_MANGA]
        if (library == null || sources == null) return Outcome.Failure(AppError.InvalidInput(PaperbackMessages.NOT_AN_ARCHIVE))
        val libraryRows = ArrayList<LibraryRow>()
        val steps: List<Pair<Path?, (String, JsonObject) -> Unit>> =
            listOf(
                library to { _, row -> libraryRows.add(libraryRowOf(row)) },
                sources to { key, record -> addSourceManga(key, record) },
                entries.named[PaperbackSchema.ENTRY_MANGA_INFO] to { key, record -> addInfo(key, record) },
                entries.named[PaperbackSchema.ENTRY_CHAPTER] to { key, record -> addChapter(key, record) },
            )
        for ((path, each) in steps) {
            if (path == null) continue
            val read = readDictionary(path, each)
            if (read is Outcome.Failure) return read
        }
        for (path in entries.progress) {
            val read = readDictionary(path) { _, marker -> addMarker(marker) }
            if (read is Outcome.Failure) return read
        }
        return Outcome.Success(assemble(libraryRows))
    }

    private class Entries(
        val named: Map<String, Path>,
        val progress: List<Path>,
    )

    // Entries are matched by the last part of their name, so one nested in a folder is found too.
    private fun entryPaths(): Entries {
        val named = LinkedHashMap<String, Path>()
        val progress = ArrayList<Path>()
        for (path in zip.listRecursively("/".toPath())) {
            if (zip.metadataOrNull(path)?.isRegularFile != true) continue
            val name = path.name
            when {
                name.startsWith(PaperbackSchema.ENTRY_PROGRESS_PREFIX) -> progress.add(path)
                name.startsWith("__") -> named[name] = path
            }
        }
        progress.sortBy { it.name }
        return Entries(named, progress)
    }

    // Streams the dictionary at [path]: every member whose value is an object is handed over with its key, others are skipped.
    private fun readDictionary(
        path: Path,
        each: (String, JsonObject) -> Unit,
    ): Outcome<Unit> {
        val size = zip.metadata(path).size
        if (size != null && size > maxEntryBytes) return Outcome.Failure(AppError.InvalidInput(PaperbackMessages.tooLarge(path.name)))
        return try {
            zip.source(path).buffer().use { source ->
                val json = JsonTokenizer(source)
                if (json.peekKind() == JsonKind.Object) {
                    json.beginObject()
                    while (json.hasNext()) {
                        input.ensureActive()
                        val key = json.nextName()
                        if (json.peekKind() == JsonKind.Object) {
                            (json.nextElement() as? JsonObject)?.let { each(key, it) }
                        } else {
                            json.skipValue()
                            tally.unreadable++
                        }
                    }
                    json.endObject()
                } else {
                    json.skipValue()
                }
                json.endDocument()
            }
            Outcome.Success(Unit)
        } catch (e: JsonLimitException) {
            Outcome.Failure(AppError.InvalidInput(PaperbackMessages.tooLarge(path.name)))
        } catch (e: JsonReadException) {
            Outcome.Failure(AppError.InvalidInput(PaperbackMessages.damaged(path.name)))
        }
    }

    private fun libraryRowOf(row: JsonObject): LibraryRow {
        val tabs = ArrayList<Tab>()
        for (raw in row.array("libraryTabs")) {
            val tab = raw as? JsonObject ?: continue
            val id = tab.text("id")
            val name = tab.text("name")?.trim()
            if (id == null || name.isNullOrEmpty()) continue
            tabs.add(Tab(id, name, tab.number("sortOrder")?.toInt() ?: 0))
        }
        return LibraryRow(
            primaryId = (row["primarySource"] as? JsonObject)?.text("id"),
            tabs = tabs,
            secondaryIds = row.array("secondarySources").mapNotNull { (it as? JsonObject)?.text("id") },
            tracked = row.array("trackedSources").isNotEmpty(),
            dateBookmarked = row.number("dateBookmarked"),
        )
    }

    private fun addSourceManga(
        id: String,
        record: JsonObject,
    ) {
        val sourceId = record.text("sourceId")
        val mangaId = record.text("mangaId")
        if (sourceId == null || mangaId == null) return
        sourceManga[id] = SourceManga(sourceId, mangaId, (record["mangaInfo"] as? JsonObject)?.text("id"))
    }

    private fun addInfo(
        id: String,
        record: JsonObject,
    ) {
        val names = record.array("titles").mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
        infos[id] =
            Info(
                titles = names.map { ForeignText.cleanTitle(it) }.filter { it.isNotEmpty() },
                cover = ForeignText.coverUrlOrNull(record.text("image")),
                status = record.text("status"),
                restricted = record.bool("hentai") == true,
                genres = genresOf(record),
            )
    }

    private fun genresOf(info: JsonObject): List<String> {
        val seen = HashSet<String>()
        val genres = ArrayList<String>()
        for (group in info.array("tags")) {
            val groupObject = group as? JsonObject ?: continue
            if (groupObject.text("label")?.lowercase() !in PaperbackSchema.genreGroups) continue
            for (tag in groupObject.array("tags")) {
                val label = (tag as? JsonObject)?.text("label") ?: continue
                if (seen.add(label.lowercase())) genres.add(label)
            }
        }
        return genres
    }

    private fun addChapter(
        id: String,
        record: JsonObject,
    ) {
        val owner = (record["sourceManga"] as? JsonObject)?.text("id")
        val chapterId = record.text("chapterId")
        if (owner != null) chapterCounts[owner] = (chapterCounts[owner] ?: 0) + 1
        // A chapter with no id of its own cannot be named by a marker; it is kept out of the table.
        if (chapterId == null) return
        chapters[id] = ChapterRow(ForeignText.keyPart(chapterId), record.number("chapNum"), record.text("name"), owner)
    }

    // The title a SOURCE_MANGA id names, built once. Null when the record or its source and manga ids are missing.
    private fun titleFor(sourceMangaId: String?): TitleRef? {
        if (sourceMangaId == null) return null
        if (titles.containsKey(sourceMangaId)) return titles[sourceMangaId]
        val record = sourceManga[sourceMangaId]
        val made =
            record?.let {
                val info = it.infoId?.let { id -> infos[id] }
                val series = SeriesRef(sourceId = PaperbackSchema.extensionId(it.sourceId), mangaId = ForeignText.keyPart(it.mangaId))
                TitleRef(
                    id = sourceMangaId,
                    series = series,
                    sourceLabel = it.sourceId,
                    title = info?.titles?.firstOrNull() ?: it.mangaId,
                    cover = info?.cover,
                    info = info,
                )
            }
        titles[sourceMangaId] = made
        return made
    }

    private fun addMarker(marker: JsonObject) {
        input.ensureActive()
        val chapter = (marker["chapter"] as? JsonObject)?.text("id")?.let { chapters[it] }
        val title = titleFor(chapter?.ownerId)
        if (chapter == null || title == null) {
            tally.unreadable++
            return
        }
        val completed = marker.bool("completed") == true
        if (completed) {
            readChapters.getOrPut(title.series) { LinkedHashSet() }.add(chapter.chapterId)
            val key = chapter.number?.let { ImportedNumbers.keyOf(it) }
            if (key == null) tally.unnumberedRead++ else readNumbers.getOrPut(title.series) { LinkedHashSet() }.add(key)
        } else if ((marker.number("lastPage") ?: 0.0) > 0.0) {
            tally.positions++
        }
        // A hidden marker is one the reader removed from Paperback's history: the chapter stays read, but it is not history.
        if (marker.bool("hidden") == true) return
        tally.visibleMarkers++
        val time = marker.number("time") ?: return
        val best = latest[title.id]
        if (best == null || time > best.time) {
            val lastPage = marker.number("lastPage") ?: 0.0
            latest[title.id] = Latest(chapter, completed, lastPage, marker.number("totalPages") ?: 0.0, time)
        }
    }

    private fun assemble(libraryRows: List<LibraryRow>): PaperbackConversion {
        val history = historyRecords()
        val tabs = LinkedHashMap<String, Tab>()
        val library = ArrayList<BackupLibraryRecord>()
        val seen = HashSet<SeriesRef>()
        for (row in libraryRows) {
            val title = titleFor(row.primaryId)
            if (title == null) {
                tally.unreadable++
                continue
            }
            if (!seen.add(title.series)) continue
            val categoryIds = LinkedHashSet<String>()
            for (tab in row.tabs) {
                if (tab.id !in tabs) tabs[tab.id] = tab
                categoryIds.add(PaperbackSchema.CATEGORY_ID_PREFIX + tab.id)
            }
            if (row.tracked) tally.trackedTitles++
            library.add(BackupLibraryRecord(entryOf(title, row, categoryIds), linkedSourcesOf(title, row)))
        }
        val categories =
            tabs.values
                .withIndex()
                .sortedWith(compareBy<IndexedValue<Tab>> { it.value.order }.thenBy { it.index })
                .mapIndexed { index, (_, tab) ->
                    val id = PaperbackSchema.CATEGORY_ID_PREFIX + tab.id
                    BackupCategory(Category(id = id, name = tab.name, sortOrder = index, updatedAtEpochMillis = 0L))
                }
        addNotes(history.size)
        report.count(COUNT_TITLES, library.size)
        report.count(COUNT_HISTORY, history.size)
        report.count(COUNT_UNREADABLE, tally.unreadable)
        return PaperbackConversion(
            library = library,
            categories = categories,
            history = history,
            readChapters = readChapters.map { (series, ids) -> ReadMarkGroup(series, ids.toList()) },
            readNumbers = readNumbers.map { (series, keys) -> ImportedNumbers(series, keys.toList()) },
        )
    }

    // The other sources Paperback lists for a title, as the file's `linkedSources`; restore keeps no home for them yet.
    private fun linkedSourcesOf(
        title: TitleRef,
        row: LibraryRow,
    ): String? {
        val linked =
            row.secondaryIds.mapNotNull { titleFor(it) }.filter { it.series != title.series }.map { other ->
                buildJsonObject {
                    put("extensionId", other.series.sourceId)
                    put("mangaId", other.series.mangaId)
                    put("sourceLabel", other.sourceLabel)
                }
            }
        return if (linked.isEmpty()) null else JsonArray(linked).toString()
    }

    private fun entryOf(
        title: TitleRef,
        row: LibraryRow,
        categoryIds: Set<String>,
    ): LibraryEntry {
        val added = PaperbackSchema.millisFromAppleSeconds(row.dateBookmarked) ?: now
        return LibraryEntry(
            series = title.series,
            sourceLabel = title.sourceLabel,
            title = title.title,
            subtitle = null,
            coverUrl = title.cover,
            imageHeaders = null,
            genres = title.info?.genres.orEmpty(),
            contentRating = if (title.info?.restricted == true) ContentRating.Restricted else null,
            status = title.info?.status,
            medium = null,
            knownChapterCount = chapterCounts[title.id],
            newChapterCount = 0,
            pinned = false,
            trackerScore = null,
            latestChapterAtEpochMillis = null,
            addedAtEpochMillis = added,
            updatedAtEpochMillis = added,
            categoryIds = categoryIds,
            lastCheckedAtEpochMillis = null,
        )
    }

    // One row per title: enough for Continue and Last Read, without 30,000 rows swamping a history that holds 3,000.
    private fun historyRecords(): List<HistoryRecord> {
        val rows = ArrayList<HistoryRecord>(latest.size)
        for ((titleId, best) in latest) {
            val title = titleFor(titleId) ?: continue
            val at = PaperbackSchema.millisFromAppleSeconds(best.time) ?: continue
            val number = best.chapter.number
            val progress =
                when {
                    best.completed -> 1.0
                    best.totalPages > 0.0 -> (best.lastPage / best.totalPages).coerceIn(0.0, 1.0)
                    else -> 0.0
                }
            rows.add(
                HistoryRecord(
                    series = title.series,
                    chapterId = best.chapter.chapterId,
                    sourceLabel = title.sourceLabel,
                    title = title.title,
                    chapterLabel = best.chapter.name ?: numberLabel(number),
                    chapterIndex = 0,
                    chapterNumber = number?.takeIf { ImportedNumbers.keyOf(it) != null }?.let { ForeignText.cleanChapterNumber(it) },
                    progressFraction = progress,
                    timeReadMs = 0L,
                    isNovel = false,
                    timestampEpochMillis = at,
                    updatedAtEpochMillis = at,
                    coverUrl = title.cover,
                ),
            )
        }
        return rows
    }

    // "Chapter 12" for 12.0 and "Chapter 12.5" for 12.5, "Chapter" for a chapter with no number.
    private fun numberLabel(number: Double?): String {
        if (number == null || number <= 0.0) return PaperbackSchema.UNKNOWN_CHAPTER_LABEL
        val whole = number == kotlin.math.floor(number) && number < WHOLE_LIMIT
        return "${PaperbackSchema.UNKNOWN_CHAPTER_LABEL} ${if (whole) number.roundToInt().toString() else number.toString()}"
    }

    private fun addNotes(historyRows: Int) {
        note(tally.unreadable, "unreadable entries")
        note(tally.trackedTitles, "titles with tracker links, which the archive holds no ids for")
        note(tally.positions, "page positions in unfinished chapters")
        note(tally.unnumberedRead, "read chapters with no chapter number, which Library Migration cannot carry over")
        note(tally.visibleMarkers - historyRows, "older history rows (the latest chapter of each title is kept)")
    }

    private fun note(
        count: Int,
        what: String,
    ) {
        if (count > 0) report.note("$count $what")
    }

    private companion object {
        const val COUNT_TITLES = "titles"
        const val COUNT_HISTORY = "history"
        const val COUNT_UNREADABLE = "unreadable"
        const val WHOLE_LIMIT = 1.0e9
    }
}

// Typed reads of one record, null for a missing field or one of another type, as Dart's jsonString, jsonNum and jsonBool.
private fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString && it.content.isNotEmpty() }?.content

private fun JsonObject.number(key: String): Double? {
    val value = this[key] as? JsonPrimitive ?: return null
    if (value is JsonNull || value.isString) return null
    return value.content.toDoubleOrNull()?.takeIf { it.isFinite() }
}

private fun JsonObject.bool(key: String): Boolean? {
    val value = this[key] as? JsonPrimitive ?: return null
    if (value is JsonNull || value.isString) return null
    return when (value.content) {
        "true" -> true
        "false" -> false
        else -> null
    }
}

private fun JsonObject.array(key: String): List<JsonElement> = (this[key] as? JsonArray) ?: emptyList()
