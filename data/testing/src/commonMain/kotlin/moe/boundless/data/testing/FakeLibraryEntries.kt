package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ChapterCounts
import moe.boundless.core.model.library.ChapterObservation
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.model.library.NewChapterArrival
import moe.boundless.core.model.library.NewLibraryEntry
import moe.boundless.core.model.library.ObservationResult
import moe.boundless.core.model.library.UpdateCandidate
import moe.boundless.core.model.library.libraryKey
import moe.boundless.core.model.parseMangaStatus
import moe.boundless.data.library.LibraryRepository

/** The edits and questions of the saved titles over a [FakeLibraryStore]: [LibraryRepository] as the database will behave. */
internal class FakeLibraryEntries(
    private val store: FakeLibraryStore,
) : LibraryRepository {
    override fun observeSaved(series: SeriesRef): Flow<Boolean> = store.titles.map { series in it }.distinctUntilChanged()

    override fun observeCount(): Flow<Int> = store.titles.map { it.size }.distinctUntilChanged()

    override fun observeSavedKeys(): Flow<Set<String>> =
        store.titles
            .map { saved ->
                saved.keys.mapTo(HashSet()) {
                    libraryKey(it)
                }
            }.distinctUntilChanged()

    override suspend fun get(series: SeriesRef): LibraryEntry? =
        store.titles.value[series]
            ?.entry
            ?.copy(categoryIds = store.shelves.value[series].orEmpty())

    override suspend fun add(entry: NewLibraryEntry): Outcome<LibraryEntry> {
        store.failWith?.let { return Outcome.Failure(it) }
        store.titles.value[entry.series]?.let {
            return Outcome.Success(it.entry.copy(categoryIds = store.shelves.value[entry.series].orEmpty()))
        }
        val stored = entry.toEntry(store.clock())
        store.titles.value = store.titles.value + (entry.series to Stored(stored))
        if (entry.categoryIds.isNotEmpty()) store.shelves.value = store.shelves.value + (entry.series to entry.categoryIds)
        store.tick()
        return Outcome.Success(stored)
    }

    override suspend fun remove(series: Collection<SeriesRef>): Outcome<Int> {
        store.failWith?.let { return Outcome.Failure(it) }
        val gone = series.toSet()
        val removed = gone.count { it in store.titles.value }
        store.titles.value = store.titles.value - gone
        store.shelves.value = store.shelves.value - gone
        store.tick()
        return Outcome.Success(removed)
    }

    override suspend fun setPinned(
        series: Collection<SeriesRef>,
        pinned: Boolean,
    ): Outcome<Int> {
        store.failWith?.let { return Outcome.Failure(it) }
        var changed = 0
        var next = store.titles.value
        for (one in series) {
            val stored = next[one] ?: continue
            if (stored.entry.pinned == pinned) continue
            next = next + (one to stored.copy(entry = stored.entry.copy(pinned = pinned)))
            changed++
        }
        store.titles.value = next
        store.tick()
        return Outcome.Success(changed)
    }

    override suspend fun applyObservations(
        observations: List<ChapterObservation>,
        checkedAtEpochMillis: Long,
    ): Outcome<ObservationResult> {
        store.failWith?.let { return Outcome.Failure(it) }
        val arrivals = mutableListOf<NewChapterArrival>()
        var changedTitles = 0
        var next = store.titles.value
        for (observation in observations) {
            val stored = next[observation.series] ?: continue
            var entry = stored.entry.copy(lastCheckedAtEpochMillis = checkedAtEpochMillis)
            val change = observation.count?.let { ChapterCounts.observe(entry.knownChapterCount, entry.newChapterCount, it) }
            if (change != null) {
                entry = entry.copy(knownChapterCount = change.known, newChapterCount = change.newCount)
                change.gained?.let { arrivals += NewChapterArrival(observation.series, entry.title, it, entry.contentRating) }
            }
            val latest = observation.latestChapterAtEpochMillis
            if (latest != null && latest > (entry.latestChapterAtEpochMillis ?: 0L)) entry = entry.copy(latestChapterAtEpochMillis = latest)
            if (entry != stored.entry) changedTitles++
            next = next + (observation.series to stored.copy(entry = entry, estimateAt = observation.estimate?.nextExpectedAtEpochMillis))
        }
        store.titles.value = next
        store.tick()
        return Outcome.Success(ObservationResult(arrivals, changedTitles))
    }

    override suspend fun markChecked(
        series: Collection<SeriesRef>,
        checkedAtEpochMillis: Long,
    ): Outcome<Unit> {
        store.failWith?.let { return Outcome.Failure(it) }
        var next = store.titles.value
        for (one in series) {
            val stored = next[one] ?: continue
            next = next + (one to stored.copy(entry = stored.entry.copy(lastCheckedAtEpochMillis = checkedAtEpochMillis)))
        }
        store.titles.value = next
        store.tick()
        return Outcome.Success(Unit)
    }

    override suspend fun noteViewed(
        series: SeriesRef,
        count: Int,
    ): Outcome<Unit> {
        store.failWith?.let { return Outcome.Failure(it) }
        val stored = store.titles.value[series] ?: return Outcome.Success(Unit)
        val change = ChapterCounts.observe(stored.entry.knownChapterCount, stored.entry.newChapterCount, count)
        val entry =
            stored.entry.copy(
                knownChapterCount = change?.known ?: stored.entry.knownChapterCount,
                newChapterCount = 0,
            )
        store.titles.value = store.titles.value + (series to stored.copy(entry = entry))
        store.tick()
        return Outcome.Success(Unit)
    }

    override suspend fun clearAllNewChapters(): Outcome<Int> {
        store.failWith?.let { return Outcome.Failure(it) }
        val with = store.titles.value.filterValues { it.entry.newChapterCount > 0 }
        if (with.isNotEmpty()) {
            store.titles.value =
                store.titles.value + with.mapValues { (_, stored) -> stored.copy(entry = stored.entry.copy(newChapterCount = 0)) }
            store.tick()
        }
        return Outcome.Success(with.size)
    }

    override suspend fun updateCandidates(): Outcome<List<UpdateCandidate>> {
        store.failWith?.let { return Outcome.Failure(it) }
        val candidates =
            store.titles.value.values
                .sortedWith(
                    compareBy({ it.entry.lastCheckedAtEpochMillis ?: 0L }, { it.entry.series.sourceId }, { it.entry.series.mangaId }),
                ).map { stored ->
                    val entry = stored.entry
                    UpdateCandidate(
                        series = entry.series,
                        title = entry.title,
                        contentRating = entry.contentRating,
                        status = parseMangaStatus(entry.status),
                        knownChapterCount = entry.knownChapterCount,
                        hasBeenOpened = stored.readCount > 0 || stored.lastReadAtEpochMillis > 0,
                        nextExpectedAtEpochMillis = stored.estimateAt,
                        categoryIds =
                            store.shelves.value[entry.series]
                                .orEmpty()
                                .toList(),
                        lastCheckedAtEpochMillis = entry.lastCheckedAtEpochMillis ?: 0L,
                        hasChapterList = !stored.lacksChapterList,
                    )
                }
        return Outcome.Success(candidates)
    }
}

/** A title as the database stores it the moment it is saved. */
internal fun NewLibraryEntry.toEntry(at: Long): LibraryEntry =
    LibraryEntry(
        series = series,
        sourceLabel = sourceLabel,
        title = title,
        subtitle = subtitle,
        coverUrl = coverUrl,
        imageHeaders = imageHeaders,
        genres = genres,
        contentRating = contentRating,
        status = status,
        medium = medium,
        knownChapterCount = knownChapterCount,
        newChapterCount = 0,
        pinned = false,
        trackerScore = null,
        latestChapterAtEpochMillis = null,
        addedAtEpochMillis = at,
        updatedAtEpochMillis = at,
        categoryIds = categoryIds,
        lastCheckedAtEpochMillis = null,
    )
