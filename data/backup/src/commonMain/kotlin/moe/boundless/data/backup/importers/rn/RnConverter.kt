package moe.boundless.data.backup.importers.rn

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SavedRepo
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.backup.BackupCategory
import moe.boundless.core.model.backup.ReadMarkGroup
import moe.boundless.core.model.backup.TrackerNames
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.data.backup.format.BackupDownload
import moe.boundless.data.backup.importers.ImportReport
import kotlin.math.floor

/** What a Boundless 2 file holds, in the canonical records, ready for the writer. */
internal class RnConversion(
    val exportedAtEpochMillis: Long,
    val stores: Map<String, JsonObject>,
    val library: List<LibraryEntry>,
    val categories: List<BackupCategory>,
    val history: List<HistoryRecord>,
    val readChapters: List<ReadMarkGroup>,
    val downloads: List<BackupDownload>,
    val extensionIds: List<String>,
    val repos: List<SavedRepo>,
    val trackingLinks: List<TrackingLink>,
)

/**
 * Converts Boundless 2's backup layout (versions 1 to 3, as `src/services/backup/types.ts` of RN 2.37.0 writes it) into
 * canonical records (backup 8.4). Titles keep their own source ids: Boundless 2's sources were extensions of the same
 * ecosystem, so an installed one opens the title and no migration is needed. Library entries are read one at a time and one
 * that is damaged is counted, never fatal. Every dropped thing becomes a note on [report]. Not thread safe, one use.
 */
internal class RnConverter(
    private val report: ImportReport,
    private val now: Long,
) {
    private val notes = ArrayList<String>()

    /** Converts [rn], the layout of a version 1 to 3 backup. */
    fun convert(rn: JsonObject): RnConversion {
        val library = rn["library"].obj()
        val settings = rn["settings"].obj()
        val categories = categoriesOf(library)
        val covers = SnapshotCovers.of(rn["history"].list())
        val titles = HashMap<SeriesRef, String>()
        val entries = libraryOf(library, categories.ids, covers, titles)
        val history = historyOf(rn["history"].list(), titles)
        val extensions = rn["extensions"].obj()
        val repos = reposOf(extensions, entries, history)
        val readChapters = readChaptersOf(library)
        val downloads = downloadsOf(rn["downloads"].list())
        val links = trackingLinksOf(rn["trackerLinks"].list())
        val stores = RnStores.of(rn, settings, notes)
        addNotes(rn, settings)
        for (note in notes) report.note(note)
        report.count(COUNT_TITLES, entries.size)
        report.count(COUNT_HISTORY, history.size)
        return RnConversion(
            exportedAtEpochMillis = rn["exportedAt"].millis() ?: now,
            stores = stores,
            library = entries,
            categories = categories.rows,
            history = history,
            readChapters = readChapters,
            downloads = downloads,
            extensionIds = repos.installed,
            repos = repos.repos,
            trackingLinks = links,
        )
    }

    private class Categories(
        val rows: List<BackupCategory>,
        val ids: Set<Long>,
    )

    private fun categoriesOf(library: JsonObject): Categories {
        val sorted = library["categories"].list().mapNotNull { it.objOrNull() }.sortedBy { it["sortOrder"].long() ?: 0L }
        val ids = LinkedHashSet<Long>()
        val rows = ArrayList<BackupCategory>()
        for (raw in sorted) {
            val id = raw["id"].long()
            val name = raw["name"].str()?.trim()
            if (id == null || name.isNullOrEmpty()) continue
            ids.add(id)
            rows.add(BackupCategory(Category(id = "$CATEGORY_PREFIX$id", name = name, sortOrder = rows.size, updatedAtEpochMillis = 0L)))
        }
        return Categories(rows, ids)
    }

    // RN's local library table keeps no cover headers, but each history row snapshots the whole Manga, which does. The newest
    // snapshot with a value wins.
    private class SnapshotCovers(
        val headers: Map<String, Map<String, String>>,
        val urls: Map<String, String>,
    ) {
        companion object {
            fun of(history: List<JsonElement>): SnapshotCovers {
                val headers = HashMap<String, Map<String, String>>()
                val urls = HashMap<String, String>()
                val newestFirst = history.mapNotNull { it.objOrNull() }.sortedByDescending { it["lastReadAt"].millis() ?: Long.MIN_VALUE }
                for (entry in newestFirst) {
                    val manga = entry["manga"].obj()
                    val chapter = entry["chapter"].obj()
                    val sourceId = chapter["sourceId"].str() ?: manga["sourceId"].str()
                    val mangaId = chapter["mangaId"].str() ?: manga["id"].str()
                    if (sourceId == null || mangaId == null) continue
                    val key = keyOf(sourceId, mangaId)
                    coverHeaders(manga)?.let { if (key !in headers) headers[key] = it }
                    manga["coverURL"].str()?.let { if (key !in urls) urls[key] = it }
                }
                return SnapshotCovers(headers, urls)
            }
        }
    }

    private fun libraryOf(
        library: JsonObject,
        categoryIds: Set<Long>,
        covers: SnapshotCovers,
        titles: MutableMap<SeriesRef, String>,
    ): List<LibraryEntry> {
        val memberships = library["mangaCategoryIds"].obj()
        val items = ArrayList<LibraryEntry>()
        var bad = 0
        for (raw in library["entries"].list()) {
            val entry = raw.objOrNull()
            val manga = entry?.get("manga").obj()
            val sourceId = manga["sourceId"].str()
            val mangaId = manga["id"].str()
            val title = manga["title"].str()
            if (entry == null || sourceId == null || mangaId == null || title == null) {
                bad++
                continue
            }
            val series = SeriesRef(sourceId, mangaId)
            val key = keyOf(sourceId, mangaId)
            titles[series] = title
            val known = entry["knownChapterIds"].list().size
            val added = entry["addedAt"].millis() ?: now
            items.add(
                LibraryEntry(
                    series = series,
                    sourceLabel = label(sourceId),
                    title = title,
                    subtitle = null,
                    coverUrl = cover(manga["coverURL"].str() ?: covers.urls[key]),
                    imageHeaders = coverHeaders(manga) ?: covers.headers[key],
                    genres = manga["tags"].list().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content },
                    contentRating = contentRatingOf(manga["contentRating"]),
                    status = manga["status"].str(),
                    medium = if (manga["medium"].str() == "novel") SourceMedium.Novel else null,
                    knownChapterCount = if (known > 0) known else manga["chapters"].int(),
                    newChapterCount = entry["newChapterCount"].int() ?: 0,
                    pinned = false,
                    trackerScore = null,
                    latestChapterAtEpochMillis = null,
                    addedAtEpochMillis = added,
                    updatedAtEpochMillis = added,
                    categoryIds =
                        memberships[key].list().mapNotNullTo(LinkedHashSet()) { id ->
                            id.long()?.takeIf { it in categoryIds }?.let { "$CATEGORY_PREFIX$it" }
                        },
                    lastCheckedAtEpochMillis = null,
                ),
            )
        }
        if (bad > 0) notes.add("$bad unreadable library entries")
        return items
    }

    private fun readChaptersOf(library: JsonObject): List<ReadMarkGroup> {
        val read = LinkedHashMap<SeriesRef, LinkedHashSet<String>>()
        var positions = 0
        for (raw in library["progress"].list().mapNotNull { it.objOrNull() }) {
            val sourceId = raw["sourceId"].str()
            val mangaId = raw["mangaId"].str()
            val chapterId = raw["chapterId"].str()
            if (sourceId == null || mangaId == null || chapterId == null) continue
            if (raw["completed"].bool() == true) {
                read.getOrPut(SeriesRef(sourceId, mangaId)) { LinkedHashSet() }.add(chapterId)
            } else if ((raw["pageIndex"].int() ?: 0) > 0) {
                positions++
            }
        }
        if (positions > 0) notes.add("page positions in $positions unfinished chapters")
        return read.map { (series, ids) -> ReadMarkGroup(series, ids.toList()) }
    }

    private fun historyOf(
        rows: List<JsonElement>,
        titles: Map<SeriesRef, String>,
    ): List<HistoryRecord> {
        val history = ArrayList<HistoryRecord>()
        var bad = 0
        for (raw in rows) {
            val entry = raw.objOrNull()
            val manga = entry?.get("manga").obj()
            val chapter = entry?.get("chapter").obj()
            val sourceId = chapter["sourceId"].str() ?: manga["sourceId"].str()
            val mangaId = chapter["mangaId"].str() ?: manga["id"].str()
            val chapterId = chapter["id"].str()
            val at = entry?.get("lastReadAt").millis()
            val series = if (sourceId != null && mangaId != null) SeriesRef(sourceId, mangaId) else null
            val title = series?.let { titles[it] } ?: manga["title"].str()
            if (entry == null || series == null || chapterId == null || at == null || title == null) {
                bad++
                continue
            }
            history.add(
                HistoryRecord(
                    series = series,
                    chapterId = chapterId,
                    sourceLabel = label(series.sourceId),
                    title = title,
                    chapterLabel = chapterLabel(chapter),
                    chapterIndex = 0,
                    chapterNumber = chapter["number"].num(),
                    progressFraction = (entry["progressFraction"].num() ?: 0.0).coerceIn(0.0, 1.0),
                    timeReadMs = entry["timeReadMs"].long() ?: 0L,
                    isNovel = manga["medium"].str() == "novel",
                    timestampEpochMillis = at,
                    updatedAtEpochMillis = at,
                    coverUrl = cover(manga["coverURL"].str()),
                ),
            )
        }
        if (bad > 0) notes.add("$bad unreadable history entries")
        return history
    }

    private class Repos(
        val repos: List<SavedRepo>,
        val installed: List<String>,
    )

    private fun reposOf(
        extensions: JsonObject,
        entries: List<LibraryEntry>,
        history: List<HistoryRecord>,
    ): Repos {
        val repos = ArrayList<SavedRepo>()
        for (repo in extensions["repos"].list().mapNotNull { it.objOrNull() }) {
            val url = repo["url"].str() ?: continue
            repos.add(SavedRepo(url = url, name = repo["name"].str() ?: url))
        }
        val installed = ArrayList<String>()
        for (raw in extensions["installed"].list().mapNotNull { it.objOrNull() }) {
            val id = raw["id"].str()
            if (id == null || id in installed) continue
            if (raw["repoURL"].str() == null) {
                // RN's bundled Komga; only restored when it was actually used.
                val used = id == KOMGA && (entries.any { it.series.sourceId == KOMGA } || history.any { it.series.sourceId == KOMGA })
                if (!used) continue
                if (repos.none { it.url == BUNDLED_KOMGA_REPO }) repos.add(SavedRepo(url = BUNDLED_KOMGA_REPO, name = BUNDLED_KOMGA_NAME))
            }
            installed.add(id)
        }
        return Repos(repos, installed)
    }

    private fun downloadsOf(rows: List<JsonElement>): List<BackupDownload> {
        val seen = HashSet<Triple<String, String, String>>()
        val downloads = ArrayList<BackupDownload>()
        for (raw in rows.mapNotNull { it.objOrNull() }) {
            val sourceId = raw["sourceId"].str()
            val mangaId = raw["mangaId"].str()
            val chapterId = raw["chapterId"].str()
            if (sourceId == null || mangaId == null || chapterId == null) continue
            if (!seen.add(Triple(sourceId, mangaId, chapterId))) continue
            downloads.add(BackupDownload(sourceId, mangaId, chapterId, raw["downloadedAt"].millis() ?: 0L))
        }
        return downloads
    }

    private fun trackingLinksOf(rows: List<JsonElement>): List<TrackingLink> {
        val links = ArrayList<TrackingLink>()
        for (raw in rows.mapNotNull { it.objOrNull() }) {
            val sourceId = raw["sourceId"].str()
            val mangaId = raw["mangaId"].str()
            val tracker = raw["tracker"].str()
            val mediaId = (raw["trackerMediaId"] as? JsonPrimitive)?.takeIf { it.content != "null" }?.content
            if (sourceId == null || mangaId == null || tracker == null || tracker !in TRACKERS || mediaId == null) continue
            links.add(TrackingLink(SeriesRef(sourceId, mangaId), tracker, mediaId))
        }
        return links
    }

    private fun addNotes(
        rn: JsonObject,
        settings: JsonObject,
    ) {
        note(rn["notes"], "notes")
        note(rn["customCovers"], "custom covers from the backup file")
        if (settings["syncPreferences"] is JsonObject) notes.add("Account Sync toggles")
        if (settings["streak"] is JsonObject) notes.add("streak counter")
    }

    private fun note(
        value: JsonElement?,
        what: String,
    ) {
        val count = value.list().size.takeIf { it > 0 } ?: value.obj().size
        if (count > 0) notes.add("$count $what")
    }

    private fun label(sourceId: String): String = if (sourceId == LOCAL) "Local" else sourceId

    // A stale `file://` cover points into the old app's container and cannot be rebased from a file, so it is dropped.
    private fun cover(url: String?): String? = url?.takeIf { !it.startsWith("file://") }

    companion object {
        private const val CATEGORY_PREFIX = "rn-"
        private const val KOMGA = "komga"
        private const val LOCAL = "local"
        private const val COUNT_TITLES = "titles"
        private const val COUNT_HISTORY = "history"

        /** The one repo Boundless 2's bundled Komga source lives in now. */
        const val BUNDLED_KOMGA_REPO: String = "https://boundless.moe/repo"
        private const val BUNDLED_KOMGA_NAME = "boundless.moe"

        private val TRACKERS =
            setOf(
                TrackerNames.ANILIST,
                TrackerNames.MAL,
                TrackerNames.KITSU,
                TrackerNames.SHIKIMORI,
                TrackerNames.BANGUMI,
                TrackerNames.MANGAUPDATES,
            )

        private fun keyOf(
            sourceId: String,
            mangaId: String,
        ): String = "$sourceId|$mangaId"

        private fun contentRatingOf(rating: JsonElement?): ContentRating? =
            when (RnSettings.contentRating(rating)) {
                "restricted" -> ContentRating.Restricted
                "mature" -> ContentRating.Mature
                else -> null
            }

        /** RN's `chapterDisplayName` (src/types/domain.ts). */
        fun chapterLabel(chapter: JsonObject): String {
            val number = chapter["number"].num() ?: 0.0
            val title = chapter["title"].str()
            if (number > 0.0) {
                val clean = if (number == floor(number) && number < WHOLE_LIMIT) number.toLong().toString() else number.toString()
                if (title != null && !title.equals("chapter $clean", ignoreCase = true)) return "Ch. $clean: $title"
                return "Chapter $clean"
            }
            return title ?: "Oneshot"
        }

        private const val WHOLE_LIMIT = 1.0e15

        /** A cover's request headers as RN's `Manga` holds them: `coverReferer` plus the free form `coverHeaders` map. */
        fun coverHeaders(manga: JsonObject): Map<String, String>? {
            val out = LinkedHashMap<String, String>()
            manga["coverReferer"].str()?.let { out["Referer"] = it }
            for ((name, value) in manga["coverHeaders"].obj()) {
                val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
                out[name] = text
            }
            return out.takeIf { it.isNotEmpty() }
        }
    }
}
