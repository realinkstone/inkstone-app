package moe.boundless.data.backup.importers.mihon

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.BackupCategory
import moe.boundless.core.model.backup.ImportedNumbers
import moe.boundless.core.model.backup.ReadMarkGroup
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.data.backup.container.ContainerErrors
import moe.boundless.data.backup.format.NodeGauge
import moe.boundless.data.backup.importers.ImportInput
import moe.boundless.data.backup.importers.ImportReport
import moe.boundless.data.backup.importers.proto.ProtoFormatException
import moe.boundless.data.backup.importers.proto.ProtoMessage
import moe.boundless.data.backup.importers.proto.ProtoReader
import okio.IOException
import okio.use

/** What a Mihon backup holds, in the canonical records, ready for the writer. */
internal class MihonConversion(
    val library: List<LibraryEntry>,
    val categories: List<BackupCategory>,
    val history: List<HistoryRecord>,
    val readChapters: List<ReadMarkGroup>,
    val readNumbers: List<ImportedNumbers>,
    val trackingLinks: List<TrackingLink>,
)

/**
 * Converts the inflated protobuf `Backup` of a Mihon (or Tachiyomi, or a fork) backup into canonical records (backup 8.2).
 * Mihon writes the manga before the categories and the source list, so the file is read twice: the first pass takes the
 * categories, the source names and the counts of what has no home here, the second takes one manga message at a time and
 * lets it go. Titles are filed under `mihon-<source id>` sources no installed source has, so a title opens only after
 * Library Migration moves it; the read chapters travel by id and by chapter number for that move.
 *
 * Every dropped thing becomes a note on [report]. A title listed twice is one title. Not thread safe, one use.
 */
internal class MihonConverter(
    private val input: ImportInput,
    private val report: ImportReport,
    private val now: Long,
    private val gauge: NodeGauge? = null,
    private val maxMessageBytes: Long = MihonSchema.MAX_MESSAGE_BYTES,
) {
    private val library = ArrayList<TitleRow>()
    private val libraryAt = HashMap<SeriesRef, Int>()
    private val history = ArrayList<HistoryRecord>()
    private val readChapters = LinkedHashMap<SeriesRef, ArrayList<String>>()
    private val readNumbers = LinkedHashMap<SeriesRef, ArrayList<Long>>()
    private val trackingLinks = ArrayList<TrackingLink>()
    private val seenLinks = HashSet<Pair<SeriesRef, String>>()
    private val tally = Tally()

    private class Tally {
        var unreadable = 0
        var localTitles = 0
        var bookmarks = 0
        var positions = 0
        var unnumberedRead = 0
        var unsupportedTrackers = 0
        var orphanedMs = 0L
    }

    /** A library title while it is being merged; [addedAt] stays null until some listing carries a date. */
    private class TitleRow(
        val series: SeriesRef,
        val sourceLabel: String,
        val title: String,
        val coverUrl: String?,
        val genres: List<String>,
        val status: String?,
        var knownChapterCount: Int?,
        var addedAt: Long?,
        val categoryIds: LinkedHashSet<String>,
    )

    /** What the first pass finds. */
    private class Prelude(
        val sourceNames: Map<Long, String>,
        val categories: List<BackupCategory>,
        val categoryIdByOrder: Map<Long, String>,
        val preferences: Int,
        val sourcePreferences: Int,
        val repos: Int,
    )

    /** Runs both passes. A failure is a value; a cancelled import throws what [ImportInput.ensureActive] throws. */
    fun convert(): Outcome<MihonConversion> {
        val prelude =
            when (val first = pass { readPrelude(it) }) {
                is Outcome.Failure -> return first
                is Outcome.Success -> first.value
            }
        val second = pass { readManga(it, prelude) }
        if (second is Outcome.Failure) return second
        addNotes(prelude)
        report.count(COUNT_TITLES, library.size)
        report.count(COUNT_HISTORY, history.size)
        report.count(COUNT_UNREADABLE, tally.unreadable)
        return Outcome.Success(
            MihonConversion(
                library = library.map { it.toEntry() },
                categories = prelude.categories,
                history = history,
                readChapters = readChapters.map { (series, ids) -> ReadMarkGroup(series, ids) },
                readNumbers = readNumbers.map { (series, keys) -> ImportedNumbers(series, keys) },
                trackingLinks = trackingLinks,
            ),
        )
    }

    // Opens the bytes afresh and runs one walk over them. Bytes that are not protobuf and a broken stream are told apart.
    private inline fun <T> pass(walk: (ProtoReader) -> T): Outcome<T> {
        val source =
            when (val opened = input.open()) {
                is Outcome.Failure -> return opened
                is Outcome.Success -> opened.value
            }
        return try {
            Outcome.Success(source.use { walk(ProtoReader(it)) })
        } catch (e: ProtoFormatException) {
            Outcome.Failure(AppError.InvalidInput(MihonMessages.NOT_A_BACKUP))
        } catch (e: IOException) {
            Outcome.Failure(ContainerErrors.of(e))
        }
    }

    // The whole file is walked, so truncation or a bad tag anywhere fails before any record is made.
    private fun readPrelude(reader: ProtoReader): Prelude {
        val sourceNames = HashMap<Long, String>()
        val categoryRows = ArrayList<ProtoMessage>()
        var recognised = false
        var preferences = 0
        var sourcePreferences = 0
        var repos = 0
        while (reader.next()) {
            input.ensureActive()
            when (reader.field) {
                MihonSchema.BACKUP_MANGA -> {
                    recognised = true
                    reader.skip()
                }

                MihonSchema.BACKUP_CATEGORIES -> {
                    recognised = true
                    nestedMessage(reader)?.let { categoryRows.add(it) }
                }

                MihonSchema.BACKUP_SOURCES -> {
                    recognised = true
                    val source = nestedMessage(reader)
                    val name = source?.string(MihonSchema.SOURCE_NAME)
                    if (source != null && name != null) sourceNames[source.varint(MihonSchema.SOURCE_ID)] = name
                }

                MihonSchema.BACKUP_PREFERENCES -> {
                    preferences++
                    reader.skip()
                }

                MihonSchema.BACKUP_SOURCE_PREFERENCES -> {
                    sourcePreferences++
                    reader.skip()
                }

                MihonSchema.BACKUP_EXTENSION_REPOS -> {
                    repos++
                    reader.skip()
                }

                else -> {
                    reader.skip()
                }
            }
        }
        if (!recognised) throw ProtoFormatException(MihonMessages.NOT_A_BACKUP)
        return preludeOf(sourceNames, categoryRows, preferences, sourcePreferences, repos)
    }

    // Mihon files a title under the `order` of each category it is in, not an id, so that is the key.
    private fun preludeOf(
        sourceNames: Map<Long, String>,
        categoryRows: List<ProtoMessage>,
        preferences: Int,
        sourcePreferences: Int,
        repos: Int,
    ): Prelude {
        val byOrder =
            categoryRows.withIndex().sortedWith(
                compareBy<IndexedValue<ProtoMessage>> { it.value.varint(MihonSchema.CATEGORY_ORDER) }.thenBy { it.index },
            )
        val categories = ArrayList<BackupCategory>()
        val idByOrder = HashMap<Long, String>()
        for ((_, row) in byOrder) {
            val name = row.string(MihonSchema.CATEGORY_NAME)?.trim()
            if (name.isNullOrEmpty()) continue
            val id = "${MihonSchema.CATEGORY_ID_PREFIX}${categories.size}"
            idByOrder.getOrPut(row.varint(MihonSchema.CATEGORY_ORDER)) { id }
            categories.add(BackupCategory(Category(id = id, name = name, sortOrder = categories.size, updatedAtEpochMillis = 0L)))
        }
        return Prelude(sourceNames, categories, idByOrder, preferences, sourcePreferences, repos)
    }

    private fun readManga(
        reader: ProtoReader,
        prelude: Prelude,
    ) {
        while (reader.next()) {
            if (reader.field != MihonSchema.BACKUP_MANGA || reader.wireType != ProtoReader.LENGTH_DELIMITED) {
                reader.skip()
                continue
            }
            input.ensureActive()
            val message = nestedMessage(reader)
            if (message == null) {
                tally.unreadable++
                continue
            }
            gauge?.created(1)
            try {
                addManga(message, prelude)
            } finally {
                gauge?.released(1)
            }
        }
    }

    // The value of a length delimited field as a message, null when it is not one or is too large to hold.
    private fun nestedMessage(reader: ProtoReader): ProtoMessage? {
        if (reader.wireType != ProtoReader.LENGTH_DELIMITED) {
            reader.skip()
            return null
        }
        return reader.bytesWithin(maxMessageBytes)?.let { ProtoMessage.parseOrNull(it) }
    }

    private fun addManga(
        manga: ProtoMessage,
        prelude: Prelude,
    ) {
        val sourceId = manga.varint(MihonSchema.MANGA_SOURCE)
        val rawUrl = manga.string(MihonSchema.MANGA_URL)
        val rawTitle = manga.string(MihonSchema.MANGA_TITLE)
        if (rawUrl == null || rawTitle == null) {
            tally.unreadable++
            return
        }
        // The Local source has no extension to open it with and its files are not in the backup.
        if (sourceId == MihonSchema.LOCAL_SOURCE_ID) {
            tally.localTitles++
            return
        }
        val favorite = manga.boolean(MihonSchema.MANGA_FAVORITE, fallback = true)
        // Read before anything is recorded, so a damaged list leaves the title out whole.
        val categoryOrders =
            if (!favorite) {
                emptyList()
            } else {
                try {
                    manga.varints(MihonSchema.MANGA_CATEGORIES)
                } catch (e: ProtoFormatException) {
                    tally.unreadable++
                    return
                }
            }
        val series = SeriesRef(sourceId = MihonSchema.extensionId(sourceId), mangaId = ForeignText.keyPart(rawUrl))
        val title = ForeignText.cleanTitle(rawTitle)
        val cover = ForeignText.coverUrlOrNull(manga.string(MihonSchema.MANGA_THUMBNAIL))
        val label = prelude.sourceNames[sourceId] ?: MihonSchema.UNKNOWN_SOURCE_LABEL

        val chapters = readChapters(manga, series)
        addHistory(manga, HistoryContext(series, label, title, cover), chapters)
        addTracking(manga, series)

        // A title outside the library is in the backup for its history, tracking or read chapters, which are all this keeps.
        if (!favorite) return
        mergeTitle(
            TitleRow(
                series = series,
                sourceLabel = label,
                title = title,
                coverUrl = cover,
                genres = manga.strings(MihonSchema.MANGA_GENRES),
                status = MihonSchema.statusName(manga.varint(MihonSchema.MANGA_STATUS)),
                knownChapterCount = chapters.count.takeIf { it > 0 },
                addedAt = timeOrNull(manga.varint(MihonSchema.MANGA_DATE_ADDED)),
                categoryIds = categoryOrders.mapNotNullTo(LinkedHashSet()) { prelude.categoryIdByOrder[it] },
            ),
        )
    }

    /** What a manga's chapters tell its history rows. Left empty when the manga has no history to describe. */
    private class ChapterFacts(
        val count: Int,
        val names: Map<String, String>,
        val numbers: Map<String, Double>,
        val read: Set<String>,
    )

    private class HistoryContext(
        val series: SeriesRef,
        val label: String,
        val title: String,
        val cover: String?,
    )

    private fun readChapters(
        manga: ProtoMessage,
        series: SeriesRef,
    ): ChapterFacts {
        // The lookups are for history rows only, so a manga without any does not build them.
        val wantsLookups = manga.has(MihonSchema.MANGA_HISTORY)
        val names = HashMap<String, String>()
        val numbers = HashMap<String, Double>()
        val read = LinkedHashSet<String>()
        val readKeys = LinkedHashSet<Long>()
        var count = 0
        for (chapter in manga.messages(MihonSchema.MANGA_CHAPTERS)) {
            val rawUrl = chapter?.string(MihonSchema.CHAPTER_URL)
            if (chapter == null || rawUrl == null) {
                tally.unreadable++
                continue
            }
            val url = ForeignText.keyPart(rawUrl)
            count++
            val raw = chapter.float(MihonSchema.CHAPTER_NUMBER)
            val number = if (raw == null || !raw.isFinite()) null else ForeignText.cleanChapterNumber(raw)
            if (wantsLookups) {
                chapter.string(MihonSchema.CHAPTER_NAME)?.let { names[url] = it }
                if (number != null && number > 0) numbers[url] = number
            }
            if (chapter.boolean(MihonSchema.CHAPTER_BOOKMARK)) tally.bookmarks++
            if (chapter.boolean(MihonSchema.CHAPTER_READ)) {
                read.add(url)
                val key = number?.let { ImportedNumbers.keyOf(it) }
                if (key == null) tally.unnumberedRead++ else readKeys.add(key)
            } else if (chapter.varint(MihonSchema.CHAPTER_LAST_PAGE) > 0) {
                tally.positions++
            }
        }
        if (read.isNotEmpty()) appendNew(readChapters.getOrPut(series) { ArrayList() }, read)
        if (readKeys.isNotEmpty()) appendNew(readNumbers.getOrPut(series) { ArrayList() }, readKeys)
        return ChapterFacts(count, names, numbers, read)
    }

    // A row with no read time is one the reader cleared from Mihon's History tab: Mihon keeps its reading time for
    // Statistics and nothing else. Here that time goes onto the title's newest remaining row, which keeps the total, never
    // shows the cleared chapter again, and cannot double when the same file is imported twice.
    private fun addHistory(
        manga: ProtoMessage,
        context: HistoryContext,
        chapters: ChapterFacts,
    ) {
        var clearedMs = 0L
        var newestRow = -1
        var newestAt = 0L
        for (row in manga.messages(MihonSchema.MANGA_HISTORY)) {
            if (row == null) {
                tally.unreadable++
                continue
            }
            val rawUrl = row.string(MihonSchema.HISTORY_URL) ?: continue
            val url = ForeignText.keyPart(rawUrl)
            val lastRead = row.varint(MihonSchema.HISTORY_LAST_READ)
            val duration = row.varint(MihonSchema.HISTORY_DURATION)
            val at = timeOrNull(lastRead)
            if (at == null) {
                clearedMs += duration
                continue
            }
            if (newestRow < 0 || at > newestAt) {
                newestRow = history.size
                newestAt = at
            }
            history.add(
                HistoryRecord(
                    series = context.series,
                    chapterId = url,
                    sourceLabel = context.label,
                    title = context.title,
                    chapterLabel = chapters.names[url] ?: MihonSchema.UNKNOWN_CHAPTER_LABEL,
                    chapterIndex = 0,
                    chapterNumber = chapters.numbers[url],
                    progressFraction = if (url in chapters.read) 1.0 else 0.0,
                    timeReadMs = duration,
                    isNovel = false,
                    timestampEpochMillis = at,
                    updatedAtEpochMillis = at,
                    coverUrl = context.cover,
                ),
            )
        }
        if (clearedMs <= 0) return
        if (newestRow < 0) {
            tally.orphanedMs += clearedMs
        } else {
            val newest = history[newestRow]
            history[newestRow] = newest.copy(timeReadMs = newest.timeReadMs + clearedMs)
        }
    }

    private fun addTracking(
        manga: ProtoMessage,
        series: SeriesRef,
    ) {
        for (track in manga.messages(MihonSchema.MANGA_TRACKING)) {
            if (track == null) {
                tally.unreadable++
                continue
            }
            val tracker = MihonSchema.trackers[track.varint(MihonSchema.TRACK_SYNC)]
            if (tracker == null) {
                tally.unsupportedTrackers++
                continue
            }
            val mediaId =
                if (track.has(MihonSchema.TRACK_MEDIA_ID)) {
                    track.varint(MihonSchema.TRACK_MEDIA_ID)
                } else {
                    track.varint(MihonSchema.TRACK_MEDIA_ID_LEGACY)
                }
            if (mediaId <= 0 || !seenLinks.add(series to tracker)) continue
            trackingLinks.add(TrackingLink(series = series, tracker = tracker, trackerMediaId = mediaId.toString()))
        }
    }

    // The same title listed twice is one row: the categories joined, the larger chapter count, the earlier date added.
    private fun mergeTitle(row: TitleRow) {
        val at = libraryAt[row.series]
        if (at == null) {
            libraryAt[row.series] = library.size
            library.add(row)
            return
        }
        val first = library[at]
        first.categoryIds.addAll(row.categoryIds)
        val known = row.knownChapterCount
        val before = first.knownChapterCount
        if (known != null && (before == null || known > before)) first.knownChapterCount = known
        val added = row.addedAt
        val firstAdded = first.addedAt
        if (added != null && (firstAdded == null || added < firstAdded)) first.addedAt = added
    }

    private fun TitleRow.toEntry(): LibraryEntry {
        val added = addedAt ?: now
        return LibraryEntry(
            series = series,
            sourceLabel = sourceLabel,
            title = title,
            subtitle = null,
            coverUrl = coverUrl,
            imageHeaders = null,
            genres = genres,
            contentRating = null,
            status = status,
            medium = null,
            knownChapterCount = knownChapterCount,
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

    // A time is a positive millisecond count a Flutter file can hold; zero or beyond is no time.
    private fun timeOrNull(millis: Long): Long? = millis.takeIf { it in 1..MihonSchema.MAX_TIME_MILLIS }

    private fun <T> appendNew(
        into: MutableList<T>,
        values: Collection<T>,
    ) {
        if (into.isEmpty()) {
            into.addAll(values)
            return
        }
        val have = HashSet(into)
        for (value in values) if (have.add(value)) into.add(value)
    }

    private fun addNotes(prelude: Prelude) {
        note(tally.unreadable, "unreadable entries")
        note(tally.localTitles, "titles from Mihon's Local source")
        note(tally.bookmarks, "bookmarked chapters")
        note(tally.positions, "page positions in unfinished chapters")
        note(
            tally.unnumberedRead,
            "read chapters with no chapter number, which Library Migration cannot carry over",
        )
        note(tally.unsupportedTrackers, "links to trackers this app does not support")
        if (tally.orphanedMs >= MILLIS_PER_MINUTE) {
            report.note("${readingTime(tally.orphanedMs)} of reading time on titles whose history was cleared")
        }
        note(prelude.repos, "extension repos")
        note(prelude.preferences, "app preferences")
        note(prelude.sourcePreferences, "source preferences")
    }

    private fun note(
        count: Int,
        what: String,
    ) {
        if (count > 0) report.note("$count $what")
    }

    // Hours with one decimal from an hour on, else whole minutes, rounded half up.
    private fun readingTime(millis: Long): String {
        if (millis < MILLIS_PER_HOUR) return "${(millis + MILLIS_PER_MINUTE / 2) / MILLIS_PER_MINUTE} minutes"
        val tenths = (millis * TENTHS + MILLIS_PER_HOUR / 2) / MILLIS_PER_HOUR
        return "${tenths / TENTHS}.${tenths % TENTHS} hours"
    }

    private companion object {
        const val MILLIS_PER_MINUTE = 60_000L
        const val MILLIS_PER_HOUR = 3_600_000L
        const val TENTHS = 10L
        const val COUNT_TITLES = "titles"
        const val COUNT_HISTORY = "history"
        const val COUNT_UNREADABLE = "unreadable"
    }
}
