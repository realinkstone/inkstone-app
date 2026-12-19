@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library.tabs

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.CategoryMembership
import moe.boundless.core.model.library.CategoryOptions
import moe.boundless.core.model.library.CategorySummary
import moe.boundless.core.model.library.LibraryCursor
import moe.boundless.core.model.library.LibraryPage
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.LibrarySourceOption
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.data.library.CategoryRepository
import moe.boundless.data.library.LibraryPages
import kotlin.reflect.KClass

/** Runs [block] with the main dispatcher under the test's control, the way the screen holders are driven in a test. */
internal fun runTabsTest(block: suspend TestScope.() -> Unit) {
    val dispatcher = StandardTestDispatcher()
    Dispatchers.setMain(dispatcher)
    try {
        runTest(dispatcher) { block() }
    } finally {
        Dispatchers.resetMain()
    }
}

/** Builds a holder in a store of its own, as the app does, so [onCleared] can be driven by [clear]. */
internal class Held<T : ViewModel>(
    type: KClass<T>,
    create: () -> T,
) {
    private val store = ViewModelStore()
    val viewModel: T = ViewModelProvider.create(store, viewModelFactory { addInitializer(type) { create() } })[type]

    fun clear() = store.clear()
}

/** [LibraryPages] that answers a fixed list of rows and counts nothing else; a test taps [tick] to say the library changed. */
internal class StubPages(
    var rows: List<LibraryRow> = emptyList(),
    var sources: List<LibrarySourceOption> = emptyList(),
) : LibraryPages {
    private val ticks = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    override val changes: Flow<Unit> = ticks

    suspend fun tick() = ticks.emit(Unit)

    /** True to serve the rows `limit` at a time behind a cursor, as the real list does; else all of them at once. */
    var paged = false

    override suspend fun page(
        query: LibraryQuery,
        after: LibraryCursor?,
        limit: Int,
        visibility: LibraryVisibility,
    ): Outcome<LibraryPage> {
        val visible = rows.filter(visibility::isVisible)
        if (!paged) return Outcome.Success(LibraryPage(if (after == null) visible else emptyList(), next = null))
        val start = after?.position ?: 0
        val chunk = visible.drop(start).take(limit)
        val next = if (start + chunk.size < visible.size) LibraryCursor(position = start + chunk.size) else null
        return Outcome.Success(LibraryPage(chunk, next))
    }

    override suspend fun continueReading(
        limit: Int,
        visibility: LibraryVisibility,
    ): Outcome<List<LibraryRow>> = Outcome.Success(emptyList())

    override suspend fun sourceOptions(): Outcome<List<LibrarySourceOption>> = Outcome.Success(sources)

    override suspend fun rows(series: Collection<SeriesRef>): Outcome<List<LibraryRow>> = Outcome.Success(emptyList())
}

/** [CategoryRepository] that shows a fixed list of shelves. The edits are not used by the tabs. */
internal class StubCategories(
    shelves: List<CategorySummary> = emptyList(),
) : CategoryRepository {
    val shelves = MutableStateFlow(shelves)
    override val summaries: Flow<List<CategorySummary>> = this.shelves
    override val uncategorizedCount: Flow<Int> = MutableStateFlow(0)

    override suspend fun create(name: String): Outcome<Category> = refused()

    override suspend fun rename(
        id: String,
        name: String,
    ): Outcome<Category> = refused()

    override suspend fun delete(id: String): Outcome<Unit> = refused()

    override suspend fun reorder(orderedIds: List<String>): Outcome<Unit> = refused()

    override suspend fun setOptions(
        id: String,
        options: CategoryOptions,
    ): Outcome<Unit> = refused()

    override suspend fun setOrder(
        id: String,
        ordered: List<SeriesRef>,
    ): Outcome<Unit> = refused()

    override fun observeShelves(series: SeriesRef): Flow<Set<String>> = MutableStateFlow(emptySet())

    override suspend fun membership(series: Collection<SeriesRef>): Outcome<Map<String, CategoryMembership>> = refused()

    override suspend fun assign(
        series: Collection<SeriesRef>,
        add: Set<String>,
        remove: Set<String>,
    ): Outcome<Int> = refused()

    private fun refused() = Outcome.Failure(AppError.Storage("The tabs never edit shelves."))
}
