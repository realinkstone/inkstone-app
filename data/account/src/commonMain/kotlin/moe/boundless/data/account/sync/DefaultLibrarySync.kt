package moe.boundless.data.account.sync

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.serialization.json.JsonObject
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.BackupCategory
import moe.boundless.core.model.backup.ReadMarkGroup
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.HistoryRecord
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.data.account.AccountRepository
import moe.boundless.data.account.AccountState
import moe.boundless.data.account.text
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.library.LinkedSources
import moe.boundless.data.library.backup.history.HistoryBackup
import moe.boundless.data.library.backup.library.LibraryBackup
import moe.boundless.data.library.sync.LibrarySyncStore
import moe.boundless.data.sources.state.InstalledSourceRepository
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * [LibrarySync] over the library backup's export and merge, so the database is touched only through code that already treats a
 * restore as a merge in one transaction. The rules that keep a sync from costing the reader their library:
 *
 * - A merge adds and takes newer rows, and a removal travels only when it is newer than the title it removes. A Replace first makes the other side hold everything it needs, then takes away what is not on the source.
 * - A Replace from an empty source is refused: an empty list on one side is far likelier a mistake than a wish to empty the other.
 * - A failure anywhere stops the call before any removal.
 * - A cloud row of a title that is only a linked copy here (Merge Duplicates removes a merged card without recording a removal) is not
 *   brought back as a card.
 */
internal class DefaultLibrarySync(
    private val accounts: AccountRepository,
    private val cloud: CloudLibraryApi,
    private val shelves: CloudShelvesApi,
    private val backup: LibraryBackup,
    private val library: LibraryRepository,
    private val store: LibrarySyncStore,
    private val sources: InstalledSourceRepository,
    private val clock: Clock,
    private val reading: CloudHistoryApi? = null,
    private val history: HistoryBackup? = null,
    private val linked: LinkedSources? = null,
) : LibrarySync {
    override suspend fun run(action: SyncAction): Outcome<SyncReport> {
        val userId =
            (accounts.state.value as? AccountState.SignedIn)?.session?.userId
                ?: return Outcome.Failure(AppError.InvalidInput("Sign in to sync your library."))
        val token = accounts.accessToken() ?: return Outcome.Failure(AppError.InvalidInput("Your session has ended. Sign in again."))
        return when (action) {
            SyncAction.PushMerge, SyncAction.PushReplace -> push(action, token, userId)
            SyncAction.PullMerge, SyncAction.PullReplace -> pull(action, token, userId)
        }
    }

    private suspend fun push(
        action: SyncAction,
        token: String,
        userId: String,
    ): Outcome<SyncReport> {
        val local =
            when (val read = localEntries()) {
                is Outcome.Failure -> return read
                is Outcome.Success -> read.value
            }
        val replace = action == SyncAction.PushReplace
        if (replace && local.isEmpty()) {
            return Outcome.Failure(
                AppError.InvalidInput("This device has no titles, so replacing the cloud library would empty it. Pull instead."),
            )
        }
        // The upsert takes whatever it is sent, so the cloud is read first: a merge leaves a row the cloud has newer, and a title
        // another device removed after this one last changed it. A Replace makes the cloud this device.
        val onCloud =
            when (val read = cloud.fetchAll(token, userId)) {
                is Outcome.Failure -> return read
                is Outcome.Success -> read.value.associateBy { it.series }
            }
        val removedOnCloud =
            if (replace) {
                emptyMap()
            } else {
                when (val read = cloud.fetchRetired(token, userId)) {
                    is Outcome.Failure -> return read
                    is Outcome.Success -> read.value.associateBy { it.series }
                }
            }
        val sending = if (replace) local else local.filterNot { laterOnCloud(it, onCloud[it.series], removedOnCloud[it.series]) }
        for (chunk in sending.map(CloudLibraryRow::of).chunked(PUSH_CHUNK)) {
            val sent = cloud.upsert(token, userId, chunk)
            if (sent is Outcome.Failure) return sent
        }
        val shelvesPushed =
            when (val sent = pushShelves(token, userId, local)) {
                is Outcome.Failure -> return sent
                is Outcome.Success -> sent.value
            }
        val historyPushed =
            when (val sent = pushHistory(token, userId, merge = !replace)) {
                is Outcome.Failure -> return sent
                is Outcome.Success -> sent.value
            }
        var retired = 0
        val retiredKeys = HashSet<SeriesRef>()
        val present = local.mapTo(HashSet()) { it.series }
        // A title the reader removed here is retired in the cloud, so another device's pull removes it too. One saved again is not.
        when (val tombs = store.tombstones()) {
            is Outcome.Failure -> {
                return tombs
            }

            is Outcome.Success -> {
                for (tomb in tombs.value) {
                    if (tomb.series in present || staysOnDevice(tomb.series.sourceId)) continue
                    // Only a live row older than the removal goes: one written since is the title saved again elsewhere.
                    val row = onCloud[tomb.series] ?: continue
                    if ((parseMillis(row.updatedAt) ?: 0L) > tomb.deletedAtEpochMillis) continue
                    val done = cloud.retire(token, userId, tomb.series, Instant.fromEpochMilliseconds(tomb.deletedAtEpochMillis).toString())
                    if (done is Outcome.Failure) return done
                    retiredKeys += tomb.series
                    retired++
                }
            }
        }
        if (replace) {
            val keep = local.mapTo(HashSet()) { it.series }
            val at = clock.now().toString()
            for (row in onCloud.values) {
                if (row.series in keep || row.series in retiredKeys) continue
                val done = cloud.retire(token, userId, row.series, at)
                if (done is Outcome.Failure) return done
                retired++
            }
        }
        return Outcome.Success(
            SyncReport(action, pushed = sending.size, removed = retired, shelves = shelvesPushed, history = historyPushed),
        )
    }

    // The cloud's word on a title is the later one when its row, or another device's removal of it, is newer than this device's.
    private fun laterOnCloud(
        entry: LibraryEntry,
        live: CloudLibraryRow?,
        removed: CloudLibraryRow?,
    ): Boolean {
        val here = entry.updatedAtEpochMillis
        val changed = live?.updatedAt?.let(::parseMillis)
        val gone = removed?.deletedAt?.let(::parseMillis)
        return (changed != null && changed > here) || (gone != null && gone > here)
    }

    private suspend fun pull(
        action: SyncAction,
        token: String,
        userId: String,
    ): Outcome<SyncReport> {
        // A title from a file on another device has nothing behind it here (an earlier push sent them).
        val onCloud =
            when (val read = cloud.fetchAll(token, userId)) {
                is Outcome.Failure -> return read
                is Outcome.Success -> read.value.filter { !staysOnDevice(it.series.sourceId) }
            }
        val retiredOnCloud =
            when (val read = cloud.fetchRetired(token, userId)) {
                is Outcome.Failure -> return read
                is Outcome.Success -> read.value
            }
        val replace = action == SyncAction.PullReplace
        if (replace && onCloud.isEmpty() && (backup.counts().titles > 0)) {
            return Outcome.Failure(
                AppError.InvalidInput("The cloud library is empty, so replacing this device would empty it. Push instead."),
            )
        }
        val now = clock.now().toEpochMilliseconds()
        val known = sources.installed.first().associateBy { it.id }
        val entries =
            onCloud.map { row ->
                known[row.series.sourceId].let { row.toEntry(now, it?.name ?: row.series.sourceId, it?.medium) }
            }
        val before =
            when (val read = localEntries()) {
                is Outcome.Failure -> return read
                is Outcome.Success -> read.value.associateBy { it.series }
            }
        val cloudShelves =
            when (val read = shelves.fetchShelves(token, userId)) {
                is Outcome.Failure -> return read
                is Outcome.Success -> read.value
            }
        val memberships =
            when (val read = shelves.fetchMemberships(token, userId)) {
                is Outcome.Failure -> return read
                is Outcome.Success -> read.value
            }
        val filed = HashMap<SeriesRef, MutableSet<String>>()
        val liveShelves = cloudShelves.mapTo(HashSet()) { it.id }
        for (link in memberships) if (link.shelfId in liveShelves) filed.getOrPut(link.series) { HashSet() } += link.shelfId
        val copies =
            when (val read = linked?.all()) {
                null -> emptySet()
                is Outcome.Failure -> return read
                is Outcome.Success -> read.value.values.flatMapTo(HashSet()) { links -> links.map { it.series } }
            }
        // A copy that also has a card of its own here is still a card; only the rows that would make a new one are skipped.
        // A title removed here and not yet retired in the cloud must not come back from it; the push that follows retires it.
        val tombs =
            when (val read = store.tombstones()) {
                is Outcome.Failure -> return read
                is Outcome.Success -> read.value.associate { it.series to it.deletedAtEpochMillis }
            }
        val filedEntries =
            entries
                .filter { entry -> entry.series !in copies || entry.series in before }
                .filter { entry -> entry.series in before || (tombs[entry.series] ?: Long.MIN_VALUE) < entry.updatedAtEpochMillis }
                .map { entry -> entry.copy(categoryIds = filed[entry.series].orEmpty()) }
        val shelfRows =
            cloudShelves.map { shelf ->
                BackupCategory(Category(shelf.id, shelf.name, shelf.sortOrder, parseMillis(shelf.updatedAt) ?: now))
            }
        val merged =
            when (val result = backup.merge(shelfRows, filedEntries.asSequence())) {
                is Outcome.Failure -> return result
                is Outcome.Success -> result.value
            }
        // A title that was here takes the cloud's row when it is newer (the query holds the same rule).
        val newer = entries.filter { entry -> before[entry.series]?.let { it.updatedAtEpochMillis < entry.updatedAtEpochMillis } == true }
        val updated =
            if (newer.isEmpty()) {
                0
            } else {
                when (val result = store.applyCloudUpdates(newer)) {
                    is Outcome.Failure -> return result
                    is Outcome.Success -> result.value
                }
            }
        // A removal elsewhere reaches here only when it is newer than the title: a title saved again since stays.
        val removedElsewhere =
            retiredOnCloud
                .filter { row -> before[row.series]?.let { it.updatedAtEpochMillis < (row.deletedAt?.let(::parseMillis) ?: 0L) } == true }
                .map { it.series }
        val keep = onCloud.mapTo(HashSet()) { it.series }
        val gone =
            if (replace) {
                (before.keys.filter { it !in keep } + removedElsewhere).distinct()
            } else {
                removedElsewhere
            }
        var removed = 0
        if (gone.isNotEmpty()) {
            removed =
                when (val result = library.remove(gone)) {
                    is Outcome.Failure -> return result
                    is Outcome.Success -> result.value
                }
        }
        val historyChanged =
            when (val result = pullHistory(token, userId, known.mapValues { it.value.name })) {
                is Outcome.Failure -> return result
                is Outcome.Success -> result.value
            }
        return Outcome.Success(
            SyncReport(
                action,
                added = merged.titlesAdded,
                updated = updated,
                removed = removed,
                shelves = merged.categoriesAdded,
                history = historyChanged,
            ),
        )
    }

    // What was opened and what was finished go up from the history backup's own export, each finished chapter with the time it was
    // marked. A merge leaves what the cloud has newer: a history row written since, and a chapter another device marked unread or
    // is reading on after this device finished it. Titles from a file on this device stay.
    private suspend fun pushHistory(
        token: String,
        userId: String,
        merge: Boolean,
    ): Outcome<Int> {
        val api = reading ?: return Outcome.Success(0)
        val backup = history ?: return Outcome.Success(0)
        val cloudHistory = HashMap<Pair<SeriesRef, String>, Long>()
        val cloudProgress = HashMap<Pair<SeriesRef, String>, CloudProgress>()
        if (merge) {
            when (val read = api.fetchHistory(token, userId)) {
                is Outcome.Failure -> {
                    return read
                }

                is Outcome.Success -> {
                    for (row in read.value) {
                        val key = historyKey(row) ?: continue
                        cloudHistory[key] = row.text("updated_at")?.let(::parseMillis) ?: 0L
                    }
                }
            }
            when (val read = api.fetchProgress(token, userId)) {
                is Outcome.Failure -> return read
                is Outcome.Success -> for (row in read.value) cloudProgress[row.series to row.chapterId] = row
            }
        }
        val rows = mutableListOf<HistoryRecord>()
        for (page in backup.exportHistory().toList()) {
            when (page) {
                is Outcome.Failure -> {
                    return page
                }

                is Outcome.Success -> {
                    page.value.filterTo(rows) { row ->
                        !staysOnDevice(row.series.sourceId) &&
                            (cloudHistory[row.series to row.chapterId]?.let { it <= row.updatedAtEpochMillis } ?: true)
                    }
                }
            }
        }
        for (chunk in rows.chunked(PUSH_CHUNK)) {
            val sent = api.upsertHistory(token, userId, chunk)
            if (sent is Outcome.Failure) return sent
        }
        val now = clock.now().toString()
        val finished = mutableListOf<CloudMark>()
        for (page in backup.exportReadMarkTimes().toList()) {
            when (page) {
                is Outcome.Failure -> {
                    return page
                }

                is Outcome.Success -> {
                    for (group in page.value) {
                        if (staysOnDevice(group.series.sourceId)) continue
                        for ((chapter, readAt) in group.readAt) {
                            val there = cloudProgress[group.series to chapter]
                            if (there != null && (there.completed || there.updatedAtEpochMillis > readAt)) continue
                            val at = if (readAt > 0L) Instant.fromEpochMilliseconds(readAt).toString() else now
                            finished += CloudMark(group.series, chapter, completed = true, atIso = at)
                        }
                    }
                }
            }
        }
        for (chunk in finished.chunked(PUSH_CHUNK)) {
            val sent = api.upsertMarks(token, userId, chunk)
            if (sent is Outcome.Failure) return sent
        }
        return Outcome.Success(rows.size)
    }

    private fun historyKey(row: JsonObject): Pair<SeriesRef, String>? {
        val source = row.text("source_id")?.takeIf(String::isNotBlank) ?: return null
        val manga = row.text("manga_id")?.takeIf(String::isNotBlank) ?: return null
        val chapter = row.text("chapter_id")?.takeIf(String::isNotBlank) ?: return null
        return SeriesRef(source, manga) to chapter
    }

    // The cloud's history and finished chapters merge in: newer rows win, nothing here is lowered or removed.
    private suspend fun pullHistory(
        token: String,
        userId: String,
        labels: Map<String, String>,
    ): Outcome<Int> {
        val api = reading ?: return Outcome.Success(0)
        val backup = history ?: return Outcome.Success(0)
        val rows =
            when (val read = api.fetchHistory(token, userId)) {
                is Outcome.Failure -> return read
                is Outcome.Success -> read.value
            }
        val progress =
            when (val read = api.fetchProgress(token, userId)) {
                is Outcome.Failure -> return read
                is Outcome.Success -> read.value
            }
        val time = progress.associate { (it.series to it.chapterId) to it.timeReadMs }
        val now = clock.now().toEpochMilliseconds()
        val records =
            rows.mapNotNull { row ->
                val series = SeriesRef(row.text("source_id").orEmpty(), row.text("manga_id").orEmpty())
                parseHistoryRow(row, labels, time[series to row.text("chapter_id").orEmpty()] ?: 0L, now)
            }
        val marks = progress.filter { it.completed }.groupBy({ it.series }, { it.chapterId }).map { ReadMarkGroup(it.key, it.value) }
        return when (val merged = backup.merge(records.asSequence(), marks.asSequence())) {
            is Outcome.Failure -> merged
            is Outcome.Success -> Outcome.Success(merged.value.historyAdded + merged.value.historyUpdated + merged.value.readMarksAdded)
        }
    }

    // The shelves and what is filed on them go up beside the titles. A shelf the reader deleted is not retired in the cloud yet.
    private suspend fun pushShelves(
        token: String,
        userId: String,
        local: List<LibraryEntry>,
    ): Outcome<Int> {
        val here =
            when (val read = backup.categories()) {
                is Outcome.Failure -> return read
                is Outcome.Success -> read.value.filter { !it.deleted }
            }
        val rows =
            here.map {
                CloudShelf(
                    it.category.id,
                    it.category.name,
                    it.category.sortOrder,
                    Instant.fromEpochMilliseconds(it.category.updatedAtEpochMillis).toString(),
                )
            }
        for (chunk in rows.chunked(PUSH_CHUNK)) {
            val sent = shelves.upsertShelves(token, userId, chunk)
            if (sent is Outcome.Failure) return sent
        }
        val known = rows.mapTo(HashSet()) { it.id }
        val links = local.flatMap { entry -> entry.categoryIds.filter { it in known }.map { CloudMembership(entry.series, it) } }
        val at = clock.now().toString()
        for (chunk in links.chunked(PUSH_CHUNK)) {
            val sent = shelves.upsertMemberships(token, userId, chunk, at)
            if (sent is Outcome.Failure) return sent
        }
        return Outcome.Success(rows.size)
    }

    // Titles from a file on this device stay here, as their history does: a push does not send them and a pull never removes them.
    private suspend fun localEntries(): Outcome<List<LibraryEntry>> {
        val entries = mutableListOf<LibraryEntry>()
        for (page in backup.export().toList()) {
            when (page) {
                is Outcome.Failure -> return page
                is Outcome.Success -> page.value.entries.filterTo(entries) { !staysOnDevice(it.series.sourceId) }
            }
        }
        return Outcome.Success(entries)
    }
}
