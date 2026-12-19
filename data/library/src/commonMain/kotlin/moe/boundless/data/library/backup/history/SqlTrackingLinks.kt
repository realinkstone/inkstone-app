package moe.boundless.data.library.backup.history

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import migrations.TrackingLinkEntity
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.SectionPreview
import moe.boundless.core.model.backup.TrackerNames
import moe.boundless.core.model.backup.TrackingLink
import moe.boundless.data.library.backup.library.StopCheck
import moe.boundless.data.library.entries.StoreAccess
import kotlin.time.Clock

/**
 * [TrackingLinks] over `trackingLinkEntity`. A merge is one transaction on the io dispatcher that reads the file's links from
 * their sequence inside it, with `INSERT OR IGNORE` for the missing ones because SQLite 3.18 has no UPSERT.
 */
internal class SqlTrackingLinks(
    database: BoundlessDatabase,
    dispatchers: DispatcherProvider,
    errorLog: ErrorLog,
    private val clock: Clock,
) : TrackingLinks {
    private val access = HistoryBackupAccess(database, dispatchers, errorLog, subject = "tracker links")
    private val store = StoreAccess(database, dispatchers, errorLog)
    private val linkRows = database.trackingLinkEntityQueries

    override fun observe(): Flow<List<TrackingLink>> =
        store.guarded(
            what = "watching the tracker links",
            fallback = emptyList(),
            source =
                linkRows
                    .selectAll { sourceId, mangaId, tracker, mediaId, _ -> TrackingLink(SeriesRef(sourceId, mangaId), tracker, mediaId) }
                    .asFlow()
                    .mapToList(store.io),
        )

    override suspend fun forTitle(series: SeriesRef): Outcome<List<TrackingLink>> =
        access.read("reading the links of a title") {
            linkRows.selectForSeries(series.sourceId, series.mangaId).executeAsList().map { it.toLink() }
        }

    override suspend fun linkedTitles(): Outcome<Set<SeriesRef>> =
        access.scan("reading the linked titles") {
            linkRows.selectLinkedTitles().executeAsList().mapTo(HashSet()) { SeriesRef(it.sourceId, it.mangaId) }
        }

    override suspend fun count(): Int = access.scanOr("counting the links", 0) { linkRows.countAll().executeAsOne().toInt() }

    // One transaction for each page, so a page agrees with itself; the next page starts after the last key, not an offset.
    override fun export(): Flow<Outcome<List<TrackingLink>>> =
        flow {
            var after: TrackingLink? = null
            while (true) {
                val cursor = after
                when (val read = access.read("reading a page of the links") { page(cursor) }) {
                    is Outcome.Failure -> {
                        emit(read)
                        return@flow
                    }

                    is Outcome.Success -> {
                        val page = read.value
                        if (page.isEmpty()) return@flow
                        emit(Outcome.Success(page))
                        if (page.size < TrackingLinks.PAGE_SIZE) return@flow
                        after = page.last()
                    }
                }
            }
        }

    override suspend fun preview(links: Sequence<TrackingLink>): Outcome<SectionPreview> {
        val stop = StopCheck(currentCoroutineContext()[Job]) { true }
        return access.scan("previewing a link restore") {
            val planned = HashSet<LinkKey>()
            walk(links, BackupTicker(stop) {}) { link ->
                val key = link.key()
                !isLinked(key) && planned.add(key)
            }.asPreview()
        }
    }

    override suspend fun merge(
        links: Sequence<TrackingLink>,
        onProgress: (done: Int) -> Unit,
        isActive: () -> Boolean,
    ): Outcome<TrackingMerge> {
        val stop = StopCheck(currentCoroutineContext()[Job], isActive)
        return access.write("restoring the links") {
            val now = clock.now().toEpochMilliseconds()
            walk(links, BackupTicker(stop, onProgress)) { link ->
                linkRows.insertLink(link.series.sourceId, link.series.mangaId, link.tracker, link.trackerMediaId, now).value > 0L
            }
        }
    }

    // The walk a preview and a merge share, so the counts are the same. [isNew] writes (merge) or plans (preview).
    private fun walk(
        links: Sequence<TrackingLink>,
        ticker: BackupTicker,
        isNew: (TrackingLink) -> Boolean,
    ): TrackingMerge {
        var added = 0
        var kept = 0
        var unreadable = 0
        ticker.start()
        for (link in links) {
            ticker.step()
            when {
                !link.isReadable() -> unreadable++
                isNew(link) -> added++
                else -> kept++
            }
        }
        ticker.finish()
        return TrackingMerge(added = added, kept = kept, unreadable = unreadable)
    }

    private fun page(after: TrackingLink?): List<TrackingLink> =
        if (after == null) {
            linkRows.firstPage(TrackingLinks.PAGE_SIZE.toLong()).executeAsList().map { it.toLink() }
        } else {
            linkRows
                .pageAfter(after.series.sourceId, after.series.mangaId, after.tracker, TrackingLinks.PAGE_SIZE.toLong())
                .executeAsList()
                .map { it.toLink() }
        }

    private fun isLinked(key: LinkKey): Boolean = linkRows.isLinked(key.sourceId, key.mangaId, key.tracker).executeAsOne() > 0L

    private fun TrackingLinkEntity.toLink(): TrackingLink = TrackingLink(SeriesRef(sourceId, mangaId), tracker, trackerMediaId)
}

private data class LinkKey(
    val sourceId: String,
    val mangaId: String,
    val tracker: String,
)

private fun TrackingLink.key(): LinkKey = LinkKey(series.sourceId, series.mangaId, tracker)

private fun TrackingLink.isReadable(): Boolean =
    series.sourceId.isNotEmpty() && series.mangaId.isNotEmpty() && trackerMediaId.isNotEmpty() && TrackerNames.isKnown(tracker)
