package moe.boundless.data.sources.runtime

import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.ChapterContent
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** What the chapters kept on this device add up to, and the one way to empty them. Shown on the Storage page. */
public interface ChapterContentStore {
    /** The bytes the kept chapters take. */
    public suspend fun bytes(): Long

    /** Forgets every kept chapter. A chapter is asked of its source the next time it is opened. */
    public suspend fun clear()
}

/** The store of a graph that keeps no chapters: nothing to measure or clear. */
internal object NoChapterContentStore : ChapterContentStore {
    override suspend fun bytes(): Long = 0L

    override suspend fun clear() {}
}

/** How long a kept chapter is trusted, and how much of them is kept. */
internal object ChapterContentPolicy {
    /** A comic's page addresses can be signed and short lived, so a copy this old is shown and asked for again behind the reader. */
    val comicFresh: Duration = 30.minutes

    /** A novel's text rarely changes, so its copy stays fresh far longer. */
    val novelFresh: Duration = 12.hours

    /** A chapter nobody opened for this long is dropped, whatever the cap says. */
    val unusedFor: Duration = 45.days

    const val MAX_BYTES: Long = 128L * 1024 * 1024
    const val MAX_ROWS: Long = 8_000

    /** A trim goes below the cap, not to it, so the next write does not trim again. */
    const val TRIM_TO_PERCENT: Long = 80

    /** A read that finds the use time older than this writes it again; every read would turn a list into a write storm. */
    val touchAfter: Duration = 5.minutes
}

/**
 * [ChapterContentCache] over `chapterContentEntity` (migration 13): a chapter a reader opened comes back at once, offline too, and is
 * asked of its source again behind the reader when the copy has aged. The table holds at most [ChapterContentPolicy.MAX_ROWS] rows
 * and [ChapterContentPolicy.MAX_BYTES] bytes and the least recently used go first. A row that cannot be read is a miss and is
 * dropped, never an error: a cache must not be able to break a chapter.
 */
internal class SqlChapterContentCache(
    database: BoundlessDatabase,
    private val dispatchers: DispatcherProvider,
    private val clock: Clock,
    private val errorLog: ErrorLog,
    private val maxBytes: Long = ChapterContentPolicy.MAX_BYTES,
    private val maxRows: Long = ChapterContentPolicy.MAX_ROWS,
) : ChapterContentCache,
    ChapterContentStore {
    private val rows = database.chapterContentEntityQueries
    private val db = database
    private val snapshots = database.seriesSnapshotEntityQueries

    override suspend fun read(
        sourceId: String,
        mangaId: String,
        chapterId: String,
    ): CachedChapterContent? =
        withContext(dispatchers.io) {
            val now = clock.now().toEpochMilliseconds()
            val row = rows.selectOne(sourceId, mangaId, chapterId).executeAsOneOrNull() ?: return@withContext null
            val content = decode(row.contentJson)
            val age = (now - row.storedAtEpochMillis).coerceAtLeast(0L)
            val unused = now - row.lastUsedEpochMillis
            if (content == null || unused > ChapterContentPolicy.unusedFor.inWholeMilliseconds) {
                rows.deleteOne(sourceId, mangaId, chapterId)
                return@withContext null
            }
            if (unused > ChapterContentPolicy.touchAfter.inWholeMilliseconds) rows.touch(now, sourceId, mangaId, chapterId)
            val fresh = if (content.text != null) ChapterContentPolicy.novelFresh else ChapterContentPolicy.comicFresh
            CachedChapterContent(content, isStale = age >= fresh.inWholeMilliseconds)
        }

    override suspend fun write(
        sourceId: String,
        mangaId: String,
        chapterId: String,
        content: ChapterContent,
    ) {
        withContext(dispatchers.io) {
            val json = encode(content)
            val size = json.encodeToByteArray().size.toLong()
            // One chapter bigger than the whole cap is not kept: it would push every other one out for nothing.
            if (size > maxBytes) return@withContext
            val now = clock.now().toEpochMilliseconds()
            db.transaction {
                rows.upsert(sourceId, mangaId, chapterId, json, size, now, now)
                trim(now)
            }
        }
    }

    override suspend fun clearSource(sourceId: String) {
        clearContent(sourceId)
        clearSnapshots(sourceId)
    }

    override suspend fun clearContent(sourceId: String) {
        withContext(dispatchers.io) { rows.deleteForSource(sourceId) }
    }

    override suspend fun clearSnapshots(sourceId: String) {
        withContext(dispatchers.io) { snapshots.deleteForSourceNotInLibrary(sourceId) }
    }

    override suspend fun readSnapshot(
        sourceId: String,
        mangaId: String,
    ): SeriesSnapshotJson? =
        withContext(dispatchers.io) {
            val row = snapshots.selectOne(sourceId, mangaId).executeAsOneOrNull() ?: return@withContext null
            val now = clock.now().toEpochMilliseconds()
            // A title the library saves keeps its copy however long nobody opened it: that copy is what opens it with no connection.
            val unused = now - row.lastUsedEpochMillis > ChapterContentPolicy.unusedFor.inWholeMilliseconds
            if (unused && !snapshots.inLibrary(sourceId, mangaId).executeAsOne()) {
                snapshots.deleteOne(sourceId, mangaId)
                return@withContext null
            }
            if (now - row.lastUsedEpochMillis > ChapterContentPolicy.touchAfter.inWholeMilliseconds) snapshots.touch(now, sourceId, mangaId)
            SeriesSnapshotJson(row.detailsJson, row.chaptersJson)
        }

    override suspend fun writeDetails(
        sourceId: String,
        mangaId: String,
        json: String,
    ) {
        writeSnapshot(sourceId, mangaId) { now -> snapshots.setDetails(json, now, now, sourceId, mangaId) }
    }

    override suspend fun writeChapters(
        sourceId: String,
        mangaId: String,
        json: String,
    ) {
        writeSnapshot(sourceId, mangaId) { now -> snapshots.setChapters(json, now, now, sourceId, mangaId) }
    }

    private suspend fun writeSnapshot(
        sourceId: String,
        mangaId: String,
        set: (Long) -> Unit,
    ) {
        withContext(dispatchers.io) {
            val now = clock.now().toEpochMilliseconds()
            db.transaction {
                snapshots.insertRow(sourceId, mangaId, now, now)
                set(now)
                if (snapshots.rowCount().executeAsOne() > SNAPSHOT_MAX_ROWS) {
                    // The library's rows count toward rowCount but are never offered, so the cap is judged on the offered ones only.
                    val offered = snapshots.selectLeastUsed(SNAPSHOT_MAX_ROWS + 1).executeAsList()
                    if (offered.size > SNAPSHOT_MAX_ROWS) {
                        for (old in offered.take((SNAPSHOT_MAX_ROWS / 5).toInt())) {
                            if (old.sourceId == sourceId && old.mangaId == mangaId) continue
                            snapshots.deleteOne(old.sourceId, old.mangaId)
                        }
                    }
                }
            }
        }
    }

    override suspend fun bytes(): Long = withContext(dispatchers.io) { rows.totals().executeAsOne().byteCount ?: 0L }

    override suspend fun clear() {
        withContext(dispatchers.io) {
            rows.deleteAll()
            snapshots.deleteAllNotInLibrary()
        }
    }

    // Rows nobody opened for long go first, then the least recently used until the table is under both caps.
    private fun trim(now: Long) {
        rows.deleteNotUsedSince(now - ChapterContentPolicy.unusedFor.inWholeMilliseconds)
        var totals = rows.totals().executeAsOne()
        if (totals.rowCount <= maxRows && (totals.byteCount ?: 0L) <= maxBytes) return
        val targetBytes = maxBytes * ChapterContentPolicy.TRIM_TO_PERCENT / 100
        val targetRows = maxRows * ChapterContentPolicy.TRIM_TO_PERCENT / 100
        var rowCount = totals.rowCount
        var byteCount = totals.byteCount ?: 0L
        while (rowCount > targetRows || byteCount > targetBytes) {
            val batch = rows.selectLeastUsed(TRIM_BATCH).executeAsList()
            if (batch.isEmpty()) break
            for (old in batch) {
                if (rowCount <= targetRows && byteCount <= targetBytes) break
                rows.deleteOne(old.sourceId, old.mangaId, old.chapterId)
                rowCount--
                byteCount -= old.bytes
            }
        }
        totals = rows.totals().executeAsOne()
        if (totals.rowCount > maxRows) errorLog.record("The chapter cache is over its row cap after a trim.", LogLevel.Warning)
    }

    private fun encode(content: ChapterContent): String =
        format.encodeToString(
            StoredChapter.serializer(),
            StoredChapter(content.pages, content.headers, content.text, content.scrambled, content.pageHeaders, content.pageRecipes),
        )

    private fun decode(json: String): ChapterContent? =
        try {
            format.decodeFromString(StoredChapter.serializer(), json).let {
                ChapterContent(
                    it.pages,
                    it.headers,
                    it.text,
                    it.scrambled,
                    pageRecipes = it.pageRecipes,
                    pageHeaders = it.pageHeaders,
                )
            }
        } catch (malformed: IllegalArgumentException) {
            null
        }

    private companion object {
        const val TRIM_BATCH = 200L
        const val SNAPSHOT_MAX_ROWS = 3_000L
        val format = Json { ignoreUnknownKeys = true }
    }
}

@Serializable
private class StoredChapter(
    val pages: List<String>,
    val headers: Map<String, String>? = null,
    val text: String? = null,
    val scrambled: Boolean = false,
    val pageHeaders: Map<String, Map<String, String>> = emptyMap(),
    val pageRecipes: Map<String, String> = emptyMap(),
)
