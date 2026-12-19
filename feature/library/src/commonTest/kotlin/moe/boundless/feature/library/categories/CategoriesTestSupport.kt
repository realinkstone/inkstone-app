package moe.boundless.feature.library.categories

import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.CategoryMembership
import moe.boundless.core.model.library.CategoryOptions
import moe.boundless.data.library.CategoryRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeLibraryPreferences
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.feature.library.CategoriesEvent
import moe.boundless.feature.library.CategoriesUiState
import moe.boundless.feature.library.CategoriesViewModel
import moe.boundless.feature.library.CategoryAssignEvent
import moe.boundless.feature.library.CategoryAssignUiState
import moe.boundless.feature.library.CategoryAssignViewModel
import moe.boundless.feature.library.screen.entry
import moe.boundless.feature.library.screen.host

/** [CategoryRepository] that records the calls the screens make, and can hold or refuse some of them. */
internal class RecordingCategories(
    private val inner: CategoryRepository,
) : CategoryRepository by inner {
    /** The `assign` calls: the titles, what was added and what was removed. */
    val assigns: MutableList<Triple<List<SeriesRef>, Set<String>, Set<String>>> = mutableListOf()

    /** The `setOptions` calls in order. */
    val optionWrites: MutableList<Pair<String, CategoryOptions>> = mutableListOf()

    /** When set, the next `create` or `assign` waits for it. */
    var hold: CompletableDeferred<Unit>? = null

    /** When set, `membership` fails with it. */
    var membershipFailure: AppError? = null

    override suspend fun create(name: String): Outcome<Category> {
        awaitHold()
        return inner.create(name)
    }

    override suspend fun setOptions(
        id: String,
        options: CategoryOptions,
    ): Outcome<Unit> {
        optionWrites += id to options
        return inner.setOptions(id, options)
    }

    override suspend fun membership(series: Collection<SeriesRef>): Outcome<Map<String, CategoryMembership>> =
        membershipFailure?.let { Outcome.Failure(it) } ?: inner.membership(series)

    override suspend fun assign(
        series: Collection<SeriesRef>,
        add: Set<String>,
        remove: Set<String>,
    ): Outcome<Int> {
        assigns += Triple(series.toList(), add, remove)
        awaitHold()
        return inner.assign(series, add, remove)
    }

    private suspend fun awaitHold() {
        val waiting = hold
        if (waiting != null) {
            hold = null
            waiting.await()
        }
    }
}

/** The category screens over fakes, made inside a [ViewModelStore] as the Apple holder does. */
internal class CategoriesFixture(
    private val dispatcher: TestDispatcher,
) {
    val library = FakeLibrary()
    val categories = RecordingCategories(library)
    val preferences = FakeLibraryPreferences()
    private val store = ViewModelStore()
    private val lanes = TestDispatcherProvider(dispatcher)

    val manage: CategoriesViewModel by lazy { store.host { CategoriesViewModel(categories, preferences, lanes) } }
    val manageState: CategoriesUiState get() = manage.state.value

    /** Opens the assignment sheet for [titles]. */
    fun assign(titles: List<SeriesRef>): CategoryAssignViewModel = store.host { CategoryAssignViewModel(titles, categories, lanes) }

    fun settle() {
        dispatcher.scheduler.advanceUntilIdle()
    }

    fun send(event: CategoriesEvent) {
        manage.onEvent(event)
        settle()
    }

    fun send(
        sheet: CategoryAssignViewModel,
        event: CategoryAssignEvent,
    ) {
        sheet.onEvent(event)
        settle()
    }

    fun clear() = store.clear()

    suspend fun shelf(name: String): Category = (library.create(name) as Outcome.Success).value

    fun title(
        id: String,
        vararg shelves: String,
    ) = library.seed(entry(id, categoryIds = shelves.toSet()))
}

internal val CategoryAssignViewModel.current: CategoryAssignUiState get() = state.value
