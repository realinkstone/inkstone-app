@file:OptIn(ExperimentalCoroutinesApi::class)

package moe.boundless.feature.library.update

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.library.CategoryOptions
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.LibraryUpdateStatus
import moe.boundless.core.preferences.LibraryUpdatePreferences
import moe.boundless.data.library.CategoryRepository
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.data.testing.FakeLibraryUpdatePreferences
import moe.boundless.data.testing.FakeLibraryUpdateRunner
import moe.boundless.data.testing.FakeLibraryUpdateStatusStore
import moe.boundless.feature.library.LibraryUpdatesEvent
import moe.boundless.feature.library.LibraryUpdatesUiState
import moe.boundless.feature.library.LibraryUpdatesViewModel

/**
 * Runs [block] with a test dispatcher as the main one, which the scope of every state holder uses, and puts the main dispatcher
 * back afterwards. The block runs on the same test scheduler, so it can advance the holder's work.
 */
internal fun runUpdatesTest(block: suspend TestScope.() -> Unit) {
    val dispatcher = StandardTestDispatcher()
    Dispatchers.setMain(dispatcher)
    try {
        runTest(dispatcher) { block() }
    } finally {
        // Ends every holder a test made, so none keeps collecting after the test.
        openStores.forEach { it.clear() }
        openStores.clear()
        Dispatchers.resetMain()
    }
}

private val openStores = mutableListOf<ViewModelStore>()

/** A preference store whose writes wait for [gate], to see what a write does when the page goes in the middle of it. */
internal class GatedUpdatePreferences(
    private val inner: LibraryUpdatePreferences,
) : LibraryUpdatePreferences by inner {
    val gate = CompletableDeferred<Unit>()

    override suspend fun update(change: (LibraryUpdateSettings) -> LibraryUpdateSettings) {
        gate.await()
        inner.update(change)
    }
}

/** The shelves of a fake library, but a write of options waits for [gate]. */
internal class GatedCategories(
    private val inner: FakeLibrary,
) : CategoryRepository by inner {
    val gate = CompletableDeferred<Unit>()

    override suspend fun setOptions(
        id: String,
        options: CategoryOptions,
    ): Outcome<Unit> {
        gate.await()
        return inner.setOptions(id, options)
    }
}

/** The Library Updates page over fakes, made inside a [ViewModelStore] as the Apple holder does, so [leave] ends its life. */
internal class UpdatesPage(
    settings: LibraryUpdateSettings = LibraryUpdateSettings(),
    lastCheck: LibraryUpdateStatus? = null,
    val library: FakeLibrary = FakeLibrary(),
    val runner: FakeLibraryUpdateRunner = FakeLibraryUpdateRunner(),
    wrapPreferences: (LibraryUpdatePreferences) -> LibraryUpdatePreferences = { it },
    wrapCategories: (FakeLibrary) -> CategoryRepository = { it },
) {
    val storedSettings = FakeLibraryUpdatePreferences(settings)
    val statusStore = FakeLibraryUpdateStatusStore(lastCheck)
    private val store = ViewModelStore().also { openStores.add(it) }
    private val preferences = wrapPreferences(storedSettings)
    private val categories = wrapCategories(library)

    val viewModel: LibraryUpdatesViewModel by lazy {
        val factory =
            viewModelFactory {
                addInitializer(LibraryUpdatesViewModel::class) { LibraryUpdatesViewModel(preferences, statusStore, runner, categories) }
            }
        ViewModelProvider.create(store, factory)[LibraryUpdatesViewModel::class]
    }

    val state: LibraryUpdatesUiState get() = viewModel.state.value

    fun send(event: LibraryUpdatesEvent) = viewModel.onEvent(event)

    fun leave() = store.clear()
}

/** Starts the page and lets its first collection run. */
internal fun TestScope.opened(page: UpdatesPage): UpdatesPage {
    page.viewModel
    advanceUntilIdle()
    return page
}

/** The options of a shelf with the figures a test cares about and the Flutter defaults for the rest. */
internal fun optionsOf(
    tracked: Boolean = true,
    sortMode: CategorySortMode = CategorySortMode.LibraryDefault,
    descending: Boolean = false,
    shown: Boolean = true,
): CategoryOptions = CategoryOptions(trackUpdates = tracked, sortMode = sortMode, sortDescending = descending, showInLibrary = shown)
