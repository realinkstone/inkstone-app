package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.library.HistorySettings
import moe.boundless.core.model.library.LibraryContentSettings
import moe.boundless.core.model.library.LibrarySettings
import moe.boundless.core.model.library.LibraryUpdateSettings

/**
 * The Library tab's preferences: sort, layout, density, badges, the chips and the Continue rail. One typed value so a
 * screen reads it once and a write changes the fields it names (`update { it.copy(...) }`) atomically. A value this build
 * does not know reads as its default.
 */
public interface LibraryPreferences {
    /** The settings now and after every change. A fresh install is `LibrarySettings()`. */
    public val settings: Flow<LibrarySettings>

    /** Applies [change] to the stored settings in one atomic write. */
    public suspend fun update(change: (LibrarySettings) -> LibrarySettings)
}

/** The History tab's preferences. Same shape and rules as [LibraryPreferences]. */
public interface HistoryPreferences {
    /** The settings now and after every change. A fresh install is `HistorySettings()`. */
    public val settings: Flow<HistorySettings>

    /** Applies [change] to the stored settings in one atomic write. */
    public suspend fun update(change: (HistorySettings) -> HistorySettings)
}

/** The Library Updates settings. Same shape and rules as [LibraryPreferences]. */
public interface LibraryUpdatePreferences {
    /** The settings now and after every change. A fresh install is `LibraryUpdateSettings()`. */
    public val settings: Flow<LibraryUpdateSettings>

    /** Applies [change] to the stored settings in one atomic write. */
    public suspend fun update(change: (LibraryUpdateSettings) -> LibraryUpdateSettings)
}

/**
 * What to do with a saved title of each rating on the Library surface. The store keeps its own set apart from the browse actions of
 * [ContentPreferences] (`library_*_action` beside the `browse_*` ones, as that interface promises), but the app binds
 * `FollowingLibraryContentPreferences`, which reads the Content settings page instead: the page has no row for the Library.
 */
public interface LibraryContentPreferences {
    /** The library surface actions now and after every change. */
    public val actions: Flow<LibraryContentSettings>

    /** Saves what to do with saved titles of [rating]. */
    public suspend fun setAction(
        rating: ContentRating,
        action: ContentAction,
    )
}
