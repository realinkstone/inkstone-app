package moe.boundless.feature.library.screen

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import moe.boundless.core.model.library.CategorySummary
import moe.boundless.data.library.CategoryRepository
import moe.boundless.data.library.LibraryRepository

/** What the rail is built from: the shelves with their counts, the titles on no shelf, and every saved title. */
internal class Shelves(
    val summaries: List<CategorySummary>,
    val uncategorized: Int,
    val total: Int,
)

/** The three store flows the rail reads, as one flow that emits once all three have answered. */
internal fun shelvesOf(
    categories: CategoryRepository,
    library: LibraryRepository,
): Flow<Shelves> = combine(categories.summaries, categories.uncategorizedCount, library.observeCount(), ::Shelves)

/**
 * The flow [source] makes, collected only while this flag is true, and not at all while it is false. It is conflated, because
 * `flatMapLatest` queues what its source sends while the collector is busy, and a burst of library changes must reach the
 * collector as one.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun <T> StateFlow<Boolean>.whileOn(source: () -> Flow<T>): Flow<T> =
    flatMapLatest { on -> if (on) source() else emptyFlow() }.conflate()
