package moe.boundless.feature.library

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.boundless.core.common.AppError
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.Outcome
import moe.boundless.core.common.ScreenError
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.common.toScreenError
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.CategoryMembership
import moe.boundless.core.model.library.CategoryOptions
import moe.boundless.core.model.library.CategorySummary
import moe.boundless.core.preferences.LibraryPreferences
import moe.boundless.data.library.CategoryRepository
import moe.boundless.feature.library.categories.CategoryRules

/**
 * State holder of the Manage Categories screen (design section 5.2): the shelves in rail order with their title counts, and the
 * edits of them. Every write finishes even when the screen goes away (`NonCancellable`) and runs one at a time in the order the
 * reader made it, and an option is changed from the shelf as it is stored when the write runs, so two quick edits of one shelf
 * do not undo each other. A refusal of a name is [CategoriesUiState.inputError]; any other failure is an error message.
 */
public class CategoriesViewModel internal constructor(
    private val categories: CategoryRepository,
    private val preferences: LibraryPreferences,
    dispatchers: DispatcherProvider,
) : ScreenViewModel<CategoriesUiState, CategoriesEvent>() {
    private val mutableState = MutableStateFlow(CategoriesUiState())
    override val state: StateFlow<CategoriesUiState> = mutableState.asStateFlow()

    private val lane = dispatchers.default.limitedParallelism(1)
    private val ids = IdSequence()
    private val writes = Mutex()

    // Everything below belongs to the lane.
    private var loaded = false
    private var shelves: List<CategorySummary> = emptyList()
    private var uncategorized = 0
    private var showAllTab = true
    private var inputError: String? = null
    private var message: UserMessage? = null

    init {
        viewModelScope.launch(lane) {
            val showAll = preferences.settings.map { it.showAllTab }.distinctUntilChanged()
            combine(categories.summaries, categories.uncategorizedCount, showAll) { list, count, shown -> Triple(list, count, shown) }
                .collect { (list, count, shown) ->
                    shelves = list
                    uncategorized = count
                    showAllTab = shown
                    loaded = true
                    publish()
                }
        }
    }

    override fun onEvent(event: CategoriesEvent) {
        viewModelScope.launch(lane) { handle(event) }
    }

    private fun handle(event: CategoriesEvent) {
        when (event) {
            is CategoriesEvent.Create -> write { categories.create(event.name) }
            is CategoriesEvent.Rename -> write { categories.rename(event.id, event.name) }
            is CategoriesEvent.Delete -> write { categories.delete(event.id) }
            is CategoriesEvent.Reorder -> write { categories.reorder(event.orderedIds) }
            is CategoriesEvent.SetTrackUpdates -> options(event.id) { it.copy(trackUpdates = event.enabled) }
            is CategoriesEvent.SetShowInLibrary -> options(event.id) { it.copy(showInLibrary = event.shown) }
            is CategoriesEvent.SetSort -> options(event.id) { CategoryRules.withSort(it, event.mode, event.descending) }
            is CategoriesEvent.SetShowAllTab -> setShowAllTab(event.shown)
            CategoriesEvent.ClearInputError -> clearInputError()
            is CategoriesEvent.MessageShown -> if (message?.id == event.id) clearMessage()
        }
    }

    private fun options(
        id: String,
        change: (CategoryOptions) -> CategoryOptions,
    ) = write {
        val stored =
            categories.summaries
                .first()
                .firstOrNull { it.category.id == id }
                ?.category
        val before = stored?.let(CategoryRules::optionsOf)
        val after = before?.let(change)
        if (after == null || after == before) Outcome.Success(Unit) else categories.setOptions(id, after)
    }

    /** Runs [work] after the writes before it, to the end even if the screen goes away, and tells a screen that is still there. */
    private fun write(work: suspend () -> Outcome<*>) {
        viewModelScope.launch(lane) {
            val outcome = withContext(NonCancellable) { writes.withLock { work() } }
            if (!isActive) return@launch
            when (outcome) {
                is Outcome.Success -> inputError = null
                is Outcome.Failure -> fail(outcome.error)
            }
            publish()
        }
    }

    private fun fail(error: AppError) {
        if (error is AppError.InvalidInput) {
            inputError = error.message
        } else {
            message = UserMessage(ids.next(), error.message, isError = true)
        }
    }

    private fun setShowAllTab(shown: Boolean) {
        viewModelScope.launch { withContext(NonCancellable) { preferences.update { it.copy(showAllTab = shown) } } }
    }

    private fun clearInputError() {
        inputError = null
        publish()
    }

    private fun clearMessage() {
        message = null
        publish()
    }

    /** Builds the state on the lane and sets it on the main dispatcher, in order (design section 4). */
    private fun publish() {
        val next =
            CategoriesUiState(
                isLoaded = loaded,
                categories = shelves.map { it.toRow() },
                uncategorizedCount = uncategorized,
                showAllTab = showAllTab,
                inputError = inputError,
                message = message,
            )
        viewModelScope.launch { mutableState.value = next }
    }

    private fun CategorySummary.toRow(): CategoryRow =
        CategoryRow(
            id = category.id,
            name = category.name,
            titleCount = titleCount,
            trackUpdates = category.trackUpdates,
            sortMode = category.sortMode,
            sortDescending = category.sortDescending,
            showInLibrary = category.showInLibrary,
        )
}

/**
 * State holder of the category assignment sheet, opened for a list of titles (design section 5.2). Each shelf is a row with a tri
 * state, none, some or all of the titles being on it. Tapping a row sets what Save will make of it, and a row not tapped is left
 * as it is. Save files and unfiles in one call and finishes even when the sheet goes away.
 */
public class CategoryAssignViewModel internal constructor(
    titles: List<SeriesRef>,
    private val categories: CategoryRepository,
    dispatchers: DispatcherProvider,
) : ScreenViewModel<CategoryAssignUiState, CategoryAssignEvent>() {
    private val mutableState = MutableStateFlow(CategoryAssignUiState())
    override val state: StateFlow<CategoryAssignUiState> = mutableState.asStateFlow()

    private val titles: List<SeriesRef> = titles.distinct()
    private val lane = dispatchers.default.limitedParallelism(1)

    // Everything below belongs to the lane.
    private var shelves: List<Category> = emptyList()
    private var shelvesRead = false
    private var memberships: Map<String, CategoryMembership> = emptyMap()
    private var membershipRead = false
    private var targets: Map<String, Boolean> = emptyMap()
    private var inputError: String? = null
    private var saving = false
    private var done = false
    private var error: ScreenError? = null

    init {
        viewModelScope.launch(lane) {
            categories.summaries.collect { list ->
                shelves = list.map { it.category }
                shelvesRead = true
                publish()
            }
        }
        viewModelScope.launch(lane) {
            when (val read = categories.membership(this@CategoryAssignViewModel.titles)) {
                is Outcome.Success -> memberships = read.value
                is Outcome.Failure -> error = read.error.toScreenError()
            }
            membershipRead = true
            publish()
        }
    }

    override fun onEvent(event: CategoryAssignEvent) {
        viewModelScope.launch(lane) { handle(event) }
    }

    private fun handle(event: CategoryAssignEvent) {
        when (event) {
            is CategoryAssignEvent.Toggle -> {
                toggle(event.id)
            }

            is CategoryAssignEvent.CreateAndTick -> {
                createAndTick(event.name)
            }

            CategoryAssignEvent.Save -> {
                save()
            }

            CategoryAssignEvent.ClearInputError -> {
                inputError = null
                publish()
            }
        }
    }

    private fun toggle(id: String) {
        if (saving || shelves.none { it.id == id }) return
        val next = CategoryRules.toggled(memberships[id] ?: CategoryMembership.None, targets[id])
        targets = if (next == null) targets - id else targets + (id to next)
        publish()
    }

    private fun createAndTick(name: String) {
        if (saving) return
        viewModelScope.launch(lane) {
            val outcome = withContext(NonCancellable) { categories.create(name) }
            if (!isActive) return@launch
            when (outcome) {
                is Outcome.Success -> {
                    val created = outcome.value
                    if (shelves.none { it.id == created.id }) shelves = shelves + created
                    targets = targets + (created.id to true)
                    inputError = null
                }

                is Outcome.Failure -> {
                    val failure = outcome.error
                    if (failure is AppError.InvalidInput) inputError = failure.message else error = failure.toScreenError()
                }
            }
            publish()
        }
    }

    private fun save() {
        if (saving || done || !shelvesRead || !membershipRead) return
        val live = shelves.mapTo(HashSet()) { it.id }
        val add = targets.filter { it.key in live && it.value }.keys
        val remove = targets.filter { it.key in live && !it.value }.keys
        if (add.isEmpty() && remove.isEmpty()) {
            done = true
            publish()
            return
        }
        saving = true
        error = null
        publish()
        viewModelScope.launch(lane) {
            val outcome = withContext(NonCancellable) { categories.assign(titles, add, remove) }
            if (!isActive) return@launch
            saving = false
            when (outcome) {
                is Outcome.Success -> done = true
                is Outcome.Failure -> error = outcome.error.toScreenError()
            }
            publish()
        }
    }

    /** Builds the state on the lane and sets it on the main dispatcher, in order (design section 4). */
    private fun publish() {
        val rows =
            shelves.map { shelf ->
                AssignRow(
                    id = shelf.id,
                    name = shelf.name,
                    membership = memberships[shelf.id] ?: CategoryMembership.None,
                    target = targets[shelf.id],
                )
            }
        val next =
            CategoryAssignUiState(
                isLoaded = shelvesRead && membershipRead,
                titleCount = titles.size,
                rows = rows,
                inputError = inputError,
                isSaving = saving,
                done = done,
                error = error,
            )
        viewModelScope.launch { mutableState.value = next }
    }
}
