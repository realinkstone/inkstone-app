package moe.boundless.data.testing

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.backup.BackupCategory
import moe.boundless.core.model.backup.SectionPreview
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.CategoryNames
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.model.library.libraryKey
import moe.boundless.core.model.library.seriesOfLibraryKey
import moe.boundless.data.library.backup.library.BackupLibraryPage
import moe.boundless.data.library.backup.library.LibraryBackup
import moe.boundless.data.library.backup.library.LibraryBackupCounts
import moe.boundless.data.library.backup.library.LibraryMerge
import kotlin.uuid.Uuid

/**
 * The library half of a backup in memory, following the same rules as the SQL port (backup design 6.3), so a feature test can
 * restore and export without a database. A merge works on a copy and keeps it only when it ends, so a failure or a cancellation
 * leaves the library as it was. The contract test of `data/library` runs against this and against the real thing.
 */
public class FakeLibraryBackup(
    private val clock: () -> Long = { 1_000L },
    private val newId: () -> String = { Uuid.random().toString() },
) : LibraryBackup {
    private var state = State()

    /** When set, every call fails with this error (the export ends with it) and changes nothing. */
    public var failWith: AppError? = null

    /** The saved titles now, in key order. */
    public val titles: List<LibraryEntry> get() = state.sortedTitles()

    /** Puts titles and shelves straight into the library, as if they had been saved there. */
    public fun seed(
        titles: List<LibraryEntry> = emptyList(),
        shelves: List<Category> = emptyList(),
    ) {
        for (title in titles) state.titles[title.series] = title
        state.shelves += shelves
    }

    override suspend fun counts(): LibraryBackupCounts =
        if (failWith !=
            null
        ) {
            LibraryBackupCounts(0, 0)
        } else {
            LibraryBackupCounts(state.titles.size, state.shelves.size)
        }

    override fun export(): Flow<Outcome<BackupLibraryPage>> =
        flow {
            failWith?.let {
                emit(Outcome.Failure(it))
                return@flow
            }
            for (page in state.sortedTitles().chunked(LibraryBackup.PAGE_SIZE)) emit(Outcome.Success(BackupLibraryPage(page)))
        }

    override suspend fun categories(): Outcome<List<BackupCategory>> {
        failWith?.let { return Outcome.Failure(it) }
        val rail = state.shelves.sortedBy { it.sortOrder }
        return Outcome.Success(rail.map { BackupCategory(it, manualOrder = state.placed[it.id].orEmpty().map(::libraryKey)) })
    }

    override suspend fun preview(
        categories: List<BackupCategory>,
        library: Sequence<LibraryEntry>,
    ): Outcome<SectionPreview> {
        failWith?.let { return Outcome.Failure(it) }
        val job = currentCoroutineContext()[Job]
        return Outcome.Success(state.copy().restore(categories, library, {}, { job?.isActive != false }).asPreview())
    }

    override suspend fun merge(
        categories: List<BackupCategory>,
        library: Sequence<LibraryEntry>,
        onProgress: (done: Int) -> Unit,
        isActive: () -> Boolean,
    ): Outcome<LibraryMerge> {
        failWith?.let { return Outcome.Failure(it) }
        val job = currentCoroutineContext()[Job]
        val working = state.copy()
        val merge = working.restore(categories, library, onProgress) { job?.isActive != false && isActive() }
        state = working
        return Outcome.Success(merge)
    }

    override suspend fun fillMedium(media: Map<String, SourceMedium>): Outcome<Int> {
        failWith?.let { return Outcome.Failure(it) }
        var filled = 0

        fun fill(
            series: SeriesRef,
            medium: SourceMedium,
        ) {
            val title = state.titles[series] ?: return
            if (title.medium != null) return
            state.titles[series] = title.copy(medium = medium)
            filled++
        }
        for ((key, medium) in media) seriesOfLibraryKey(key)?.let { fill(it, medium) }
        for ((key, medium) in media) {
            if (':' in key) continue
            for (series in state.titles.keys.filter { it.sourceId == key }) fill(series, medium)
        }
        return Outcome.Success(filled)
    }

    private inner class State(
        val titles: MutableMap<SeriesRef, LibraryEntry> = HashMap(),
        val shelves: MutableList<Category> = ArrayList(),
        val placed: MutableMap<String, List<SeriesRef>> = HashMap(),
    ) {
        fun copy(): State = State(HashMap(titles), ArrayList(shelves), HashMap(placed))

        fun sortedTitles(): List<LibraryEntry> = titles.values.sortedWith(compareBy({ it.series.sourceId }, { it.series.mangaId }))

        fun restore(
            categories: List<BackupCategory>,
            library: Sequence<LibraryEntry>,
            onProgress: (Int) -> Unit,
            isActive: () -> Boolean,
        ): LibraryMerge {
            fun check() {
                if (!isActive()) throw CancellationException("The library backup was cancelled.")
            }
            check()
            val now = clock()
            val remap = HashMap<String, String>()
            val made = ArrayList<Pair<Category, List<String>>>()
            var unreadable = 0
            for (record in categories.sortedBy { it.category.sortOrder }) {
                if (record.deleted) continue
                val name = CategoryNames.clean(record.category.name)
                if (name.isEmpty()) {
                    unreadable++
                    continue
                }
                val same = shelves.firstOrNull { CategoryNames.key(it.name) == CategoryNames.key(name) }
                if (same != null) {
                    remap[record.category.id] = same.id
                    continue
                }
                val fileId = record.category.id
                val usable = UUID_SHAPE.matches(fileId) && shelves.none { it.id == fileId }
                var id = if (usable) fileId else newId()
                while (shelves.any { it.id == id }) id = newId()
                val shelf =
                    record.category.copy(
                        id = id,
                        name = name,
                        sortOrder = (shelves.maxOfOrNull { it.sortOrder } ?: -1) + 1,
                        updatedAtEpochMillis = now,
                    )
                shelves += shelf
                remap[fileId] = id
                made += shelf to record.manualOrder
            }
            var added = 0
            var updated = 0
            var unchanged = 0
            var done = 0
            for (entry in library) {
                val series = entry.series
                if (series.sourceId.isEmpty() || series.mangaId.isEmpty()) {
                    unreadable++
                } else {
                    val wanted = entry.categoryIds.mapNotNullTo(HashSet()) { remap[it] }
                    val here = titles[series]
                    val gained = wanted - here?.categoryIds.orEmpty()
                    when {
                        here == null -> {
                            titles[series] = entry.stored(wanted)
                            added++
                        }

                        gained.isEmpty() -> {
                            unchanged++
                        }

                        else -> {
                            titles[series] = here.copy(categoryIds = here.categoryIds + gained, updatedAtEpochMillis = now)
                            updated++
                        }
                    }
                }
                done++
                if (done % LibraryBackup.CHECKPOINT == 0) {
                    check()
                    onProgress(done)
                }
            }
            check()
            if (done % LibraryBackup.CHECKPOINT != 0) onProgress(done)
            for ((shelf, order) in made) {
                val members = titles.filterValues { shelf.id in it.categoryIds }.keys
                placed[shelf.id] = order.distinct().mapNotNull(::seriesOfLibraryKey).filter { it in members }
            }
            return LibraryMerge(added, updated, unchanged, made.size, unreadable, remap)
        }
    }

    // What a column can hold: none is stored for a negative total or score and for a time before the epoch.
    private fun LibraryEntry.stored(shelves: Set<String>): LibraryEntry =
        copy(
            knownChapterCount = knownChapterCount?.takeIf { it >= 0 },
            newChapterCount = newChapterCount.coerceAtLeast(0),
            trackerScore = trackerScore?.takeIf { it >= 0.0 && it.isFinite() },
            latestChapterAtEpochMillis = latestChapterAtEpochMillis?.takeIf { it > 0L },
            lastCheckedAtEpochMillis = lastCheckedAtEpochMillis?.takeIf { it > 0L },
            categoryIds = shelves,
        )

    private companion object {
        val UUID_SHAPE: Regex = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
    }
}
