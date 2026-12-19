package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.library.HistorySettings
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.library.LibrarySettings
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.preferences.HistoryPreferences
import moe.boundless.core.preferences.LibraryContentPreferences
import moe.boundless.core.preferences.LibraryPreferences
import moe.boundless.core.preferences.LibraryUpdatePreferences

/** In-memory [LibraryPreferences]. */
public class FakeLibraryPreferences(
    initial: LibrarySettings = LibrarySettings(),
) : LibraryPreferences {
    private val state = MutableStateFlow(initial)
    override val settings: Flow<LibrarySettings> = state

    override suspend fun update(change: (LibrarySettings) -> LibrarySettings) {
        state.value = change(state.value)
    }
}

/** In-memory [HistoryPreferences]. */
public class FakeHistoryPreferences(
    initial: HistorySettings = HistorySettings(),
) : HistoryPreferences {
    private val state = MutableStateFlow(initial)
    override val settings: Flow<HistorySettings> = state

    override suspend fun update(change: (HistorySettings) -> HistorySettings) {
        state.value = change(state.value)
    }
}

/** In-memory [LibraryUpdatePreferences]. */
public class FakeLibraryUpdatePreferences(
    initial: LibraryUpdateSettings = LibraryUpdateSettings(),
) : LibraryUpdatePreferences {
    private val state = MutableStateFlow(initial)
    override val settings: Flow<LibraryUpdateSettings> = state

    override suspend fun update(change: (LibraryUpdateSettings) -> LibraryUpdateSettings) {
        state.value = change(state.value)
    }
}

/** In-memory [LibraryContentPreferences]. */
public class FakeLibraryContentPreferences(
    initial: LibraryContentSettings = LibraryContentSettings(),
) : LibraryContentPreferences {
    private val state = MutableStateFlow(initial)
    override val actions: Flow<LibraryContentSettings> = state

    override suspend fun setAction(
        rating: ContentRating,
        action: ContentAction,
    ) {
        state.value = state.value.withAction(rating, action)
    }
}
