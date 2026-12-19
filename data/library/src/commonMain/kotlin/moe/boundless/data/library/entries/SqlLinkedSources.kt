package moe.boundless.data.library.entries

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.Outcome
import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryMatch
import moe.boundless.core.model.library.LinkedSource
import moe.boundless.core.model.library.SourceBinding
import moe.boundless.core.model.library.linkTitleKey
import moe.boundless.data.library.LinkedSources

/** [LinkedSources] over the `libraryLinkedSourceEntity` table of 11.sqm. Every write is one transaction. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class SqlLinkedSources(
    database: BoundlessDatabase,
    dispatchers: DispatcherProvider,
    errorLog: ErrorLog,
) : LinkedSources {
    private val access = StoreAccess(database, dispatchers, errorLog)
    private val links = database.libraryLinkedSourceEntityQueries
    private val entries = database.libraryEntryEntityQueries

    override fun observe(owner: SeriesRef): Flow<List<LinkedSource>> =
        access.guarded(
            what = "watching the linked sources of a title",
            fallback = emptyList(),
            source =
                links
                    .selectForOwner(owner.sourceId, owner.mangaId)
                    .asFlow()
                    .mapToList(access.io)
                    .map { rows -> rows.map { LinkedSource(SeriesRef(it.linkedSourceId, it.linkedMangaId), it.linkedLabel) } }
                    .distinctUntilChanged(),
        )

    // A saved title is its own owner. Any other title is looked up as a copy, again whenever a link changes, so a copy
    // that is unlinked stops finding an owner.
    override fun observeBinding(series: SeriesRef): Flow<SourceBinding?> =
        access.guarded(
            what = "watching the sources of a title",
            fallback = null,
            source =
                combine(
                    bindingOf(series),
                    links
                        .selectOwnerOfCopy(series.sourceId, series.mangaId)
                        .asFlow()
                        .mapToList(access.io)
                        .map { rows -> rows.firstOrNull()?.let { SeriesRef(it.sourceId, it.mangaId) } }
                        .distinctUntilChanged()
                        .flatMapLatest { owner -> if (owner == null) flowOf(null) else bindingOf(owner) },
                ) { own, viaCopy -> own ?: viaCopy }.distinctUntilChanged(),
        )

    private fun bindingOf(owner: SeriesRef): Flow<SourceBinding?> =
        entries
            .selectLabel(owner.sourceId, owner.mangaId)
            .asFlow()
            .mapToList(access.io)
            .map { it.firstOrNull() }
            .distinctUntilChanged()
            .flatMapLatest { label ->
                if (label == null) {
                    flowOf(null)
                } else {
                    observe(owner).map { SourceBinding(owner, label, it) }.distinctUntilChanged()
                }
            }

    override suspend fun add(
        owner: SeriesRef,
        link: LinkedSource,
    ): Outcome<Boolean> =
        access.outcome("linking a source") {
            val saved = entries.isSaved(owner.sourceId, owner.mangaId).executeAsOne() > 0L
            val own = link.series == owner
            val there = links.isLinked(owner.sourceId, owner.mangaId, link.series.sourceId, link.series.mangaId).executeAsOne() > 0L
            if (!saved || own || there) return@outcome false
            val position = links.countForOwner(owner.sourceId, owner.mangaId).executeAsOne()
            links.insertLink(owner.sourceId, owner.mangaId, link.series.sourceId, link.series.mangaId, link.sourceLabel, position)
            true
        }

    override suspend fun remove(
        owner: SeriesRef,
        link: SeriesRef,
    ): Outcome<Boolean> =
        access.outcome("unlinking a source") {
            val there = links.isLinked(owner.sourceId, owner.mangaId, link.sourceId, link.mangaId).executeAsOne() > 0L
            if (there) links.deleteLink(owner.sourceId, owner.mangaId, link.sourceId, link.mangaId)
            there
        }

    override suspend fun matchFromOtherSource(
        title: String,
        sourceId: String,
    ): Outcome<LibraryMatch?> =
        access.outcome("looking for the same title in another source") {
            val key = linkTitleKey(title)
            if (key.isEmpty()) return@outcome null
            val pattern =
                "%" +
                    key
                        .substringBefore(' ')
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_") + "%"
            links
                .selectMatchCandidates(sourceId, pattern)
                .executeAsList()
                .firstOrNull { linkTitleKey(it.title) == key }
                ?.let { LibraryMatch(owner = SeriesRef(it.sourceId, it.mangaId), sourceLabel = it.sourceLabel, title = it.title) }
        }

    override suspend fun ownerOf(copy: SeriesRef): SeriesRef? =
        access.read("finding the title a copy is linked to", null) {
            links.selectOwnerOfCopy(copy.sourceId, copy.mangaId).executeAsOneOrNull()?.let { SeriesRef(it.sourceId, it.mangaId) }
        }

    override suspend fun all(): Outcome<Map<SeriesRef, List<LinkedSource>>> =
        access.outcome("reading the linked sources") {
            val grouped = LinkedHashMap<SeriesRef, MutableList<LinkedSource>>()
            for (row in links.selectEvery().executeAsList()) {
                grouped.getOrPut(SeriesRef(row.sourceId, row.mangaId)) { ArrayList(1) } +=
                    LinkedSource(SeriesRef(row.linkedSourceId, row.linkedMangaId), row.linkedLabel)
            }
            grouped
        }
}
